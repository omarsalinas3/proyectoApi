package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.correo.EnvioCorreo;
import com.proyecto.servicios.correo.MensajeCorreo;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.entity.transaccion.TransaccionEntity;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DisplayName("Pruebas Unitarias - Envío del ticket por correo al quedar exitoso el pago")
class EnvioTicketPorCorreoTest {

    private final TransaccionRepository transacciones = mock(TransaccionRepository.class);
    private final TicketService tickets = mock(TicketService.class);
    private final EnvioCorreo correo = mock(EnvioCorreo.class);
    private final EnvioTicketPorCorreo envio = new EnvioTicketPorCorreo(transacciones, tickets, correo);
    private UsuarioEntity ana;

    @BeforeEach
    void setUp() {
        ana = UsuarioEntity.builder().id(5L).nombre("Ana").apellidoPaterno("López").correo("ana@correo.com").build();
        TransaccionEntity tx = TransaccionEntity.builder().id(7L).upc("TXABC").usuario(ana).build();
        when(transacciones.findById(7L)).thenReturn(Optional.of(tx));
        when(tickets.operacionConTicket(eq("TXABC"), any())).thenReturn(TransaccionHistorialResponse.builder().upc("TXABC")
                .estatus(EstatusTransaccionEnum.EXITOSA).servicio("CFE").monto(new BigDecimal("100")).folio("123").build());
        when(tickets.pdf(any(), anyString())).thenReturn(new byte[]{'%', 'P'});
        // Los datos del correo se arman con el formateador real del ticket
        com.proyecto.servicios.service.Impl.TicketServiceImpl formato = new com.proyecto.servicios.service.Impl.TicketServiceImpl(
                mock(com.proyecto.servicios.service.TransaccionService.class),
                mock(com.proyecto.servicios.repositorys.cliente.UsuarioRepository.class), "America/Mexico_City", "real", "800 000 0000", "24 h");
        when(tickets.detalleCorreo(any())).thenAnswer(i -> formato.detalleCorreo(i.getArgument(0)));
    }

    @Test
    @DisplayName("Envía al correo del cliente el comprobante con el PDF adjunto, como titular de la operación")
    void enviaTicket() {
        envio.alFinalizarPago(new PagoFinalizadoEvent(7L));

        ArgumentCaptor<MensajeCorreo> mensaje = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(correo).enviar(mensaje.capture());
        assertEquals("ana@correo.com", mensaje.getValue().para());
        assertTrue(mensaje.getValue().texto().contains("CFE") && mensaje.getValue().texto().contains("$100.00"));
        assertEquals("ticket-TXABC.pdf", mensaje.getValue().adjuntos().get(0).nombre());
        verify(tickets).operacionConTicket("TXABC", new UsuarioAutenticado(5L, "ana@correo.com", RolEnum.CLIENTE));
        verify(tickets).pdf(any(), eq("Ana López"));
    }

    @Test
    @DisplayName("Sin servicio ni folio usa textos genéricos")
    void sinServicioNiFolio() {
        when(tickets.operacionConTicket(eq("TXABC"), any())).thenReturn(TransaccionHistorialResponse.builder().upc("TXABC").build());

        envio.alFinalizarPago(new PagoFinalizadoEvent(7L));

        ArgumentCaptor<MensajeCorreo> mensaje = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(correo).enviar(mensaje.capture());
        assertTrue(mensaje.getValue().texto().contains("Servicio: " + com.proyecto.servicios.util.FormatoTicket.SIN_DATO),
                mensaje.getValue().texto());
    }

    @Test
    @DisplayName("Sin correo, sin cliente o sin transacción no se envía nada")
    void sinDestinatario() {
        ana.setCorreo(" ");
        envio.alFinalizarPago(new PagoFinalizadoEvent(7L));
        when(transacciones.findById(8L)).thenReturn(Optional.of(TransaccionEntity.builder().id(8L).upc("TX8").build()));
        envio.alFinalizarPago(new PagoFinalizadoEvent(8L));
        when(transacciones.findById(9L)).thenReturn(Optional.empty());
        envio.alFinalizarPago(new PagoFinalizadoEvent(9L));
        ana.setCorreo(null);
        envio.alFinalizarPago(new PagoFinalizadoEvent(7L));

        verifyNoInteractions(correo);
    }

    @Test
    @DisplayName("Un fallo al armar o enviar el ticket se registra sin propagarse (el pago ya quedó aplicado)")
    void falloNoSePropaga() {
        when(tickets.operacionConTicket(eq("TXABC"), any())).thenThrow(new ValidacionNegocioException("no exitosa"));

        assertDoesNotThrow(() -> envio.alFinalizarPago(new PagoFinalizadoEvent(7L)));
        verifyNoInteractions(correo);
    }

    @Test
    @DisplayName("Pago rechazado: envía el comprobante del rechazo con el código de respuesta")
    void enviaRechazo() {
        when(tickets.operacionConTicket(eq("TXABC"), any())).thenReturn(TransaccionHistorialResponse.builder().upc("TXABC")
                .estatus(EstatusTransaccionEnum.RECHAZADA).servicio("Telcel").monto(new BigDecimal("50"))
                .codigoProveedor("-1").build());

        envio.alFinalizarPago(new PagoFinalizadoEvent(7L));

        ArgumentCaptor<MensajeCorreo> mensaje = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(correo).enviar(mensaje.capture());
        assertEquals("Operación rechazada TXABC", mensaje.getValue().asunto());
        assertTrue(mensaje.getValue().texto().contains("Número de autorización: -1")
                && mensaje.getValue().texto().contains("No se realizó ningún cargo"), mensaje.getValue().texto());
        assertTrue(mensaje.getValue().html().contains("Pago rechazado"));
        assertEquals("ticket-TXABC.pdf", mensaje.getValue().adjuntos().get(0).nombre());
    }

    @Test
    @DisplayName("Rechazo sin código de respuesta usa el texto genérico")
    void rechazoSinCodigo() {
        when(tickets.operacionConTicket(eq("TXABC"), any())).thenReturn(TransaccionHistorialResponse.builder().upc("TXABC")
                .estatus(EstatusTransaccionEnum.RECHAZADA).build());

        envio.alFinalizarPago(new PagoFinalizadoEvent(7L));

        ArgumentCaptor<MensajeCorreo> mensaje = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(correo).enviar(mensaje.capture());
        assertTrue(mensaje.getValue().texto().contains(com.proyecto.servicios.util.FormatoTicket.SIN_DATO));
    }
}
