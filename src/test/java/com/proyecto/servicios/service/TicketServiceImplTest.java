package com.proyecto.servicios.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.Impl.TicketServiceImpl;
import com.proyecto.servicios.util.FormatoTicket;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * El ticket es un PDF real: se lee de vuelta con OpenPDF para comprobar lo que el cliente verá impreso.
 */
@DisplayName("Pruebas Unitarias - Ticket del pago en PDF")
class TicketServiceImplTest {

    private final TransaccionService transacciones = mock(TransaccionService.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final UsuarioAutenticado ana = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);

    private TicketServiceImpl servicio(String modo) {
        return new TicketServiceImpl(transacciones, usuarios, "America/Mexico_City", modo, "800 123 4567", "24 h");
    }

    private static TransaccionHistorialResponse.TransaccionHistorialResponseBuilder pago() {
        return TransaccionHistorialResponse.builder()
                .upc("TXABC12345").estatus(EstatusTransaccionEnum.EXITOSA)
                .servicio("CFE").producto("Pago de luz").referencia("123456781")
                .monto(new BigDecimal("1345.5")).comision(new BigDecimal("0"))
                .folio("100024988").idTransaccionProveedor(291437188L).numCuenta("4152000000001234")
                .fecha(OffsetDateTime.of(2026, 11, 27, 18, 30, 5, 0, ZoneOffset.UTC));
    }

    private static String texto(byte[] pdf) throws IOException {
        PdfReader lector = new PdfReader(pdf);
        try {
            StringBuilder todo = new StringBuilder();
            PdfTextExtractor extractor = new PdfTextExtractor(lector);
            for (int i = 1; i <= lector.getNumberOfPages(); i++) {
                todo.append(extractor.getTextFromPage(i)).append('\n');
            }
            return todo.toString();
        } finally {
            lector.close();
        }
    }

    @Test
    @DisplayName("Pago de servicio: PDF con monto, referencia, folio, fecha en hora de México, cuenta enmascarada y titular")
    void pagoDeServicio() throws IOException {
        when(transacciones.detalle("TXABC12345", ana)).thenReturn(pago().build());
        when(usuarios.findById(5L)).thenReturn(Optional.of(UsuarioEntity.builder()
                .nombre("Ana").segundoNombre(" ").apellidoPaterno("López").apellidoMaterno("Ruiz").build()));

        byte[] pdf = servicio("real").generar("TXABC12345", ana);

        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
        String t = texto(pdf);
        assertTrue(t.contains("Comprobante de pago"), t);
        assertTrue(t.contains("$1,345.50"), t);
        assertTrue(t.contains("123456781"), t);
        assertTrue(t.contains("100024988"), t);
        assertTrue(t.contains("291437188"), t);
        assertTrue(t.contains("27/11/2026 12:30:05"), t);
        assertTrue(t.contains("1234") && !t.contains("4152000000001234"), "la cuenta va enmascarada: " + t);
        assertTrue(t.contains("Ana López Ruiz"), t);
        assertFalse(t.contains("SIMULADA"), t);
    }

    @Test
    @DisplayName("Recarga en modo simulado: muestra teléfono, fecha de aplicación y la leyenda de operación simulada")
    void recargaSimulada() throws IOException {
        TransaccionHistorialResponse recarga = pago().referencia(null).telefono("5555555551").comision(null)
                .fechaActualizacion(OffsetDateTime.of(2026, 11, 27, 19, 0, 0, 0, ZoneOffset.UTC))
                .idTransaccionProveedor(null).folio(null).numCuenta(null).servicio(" ").build();

        String t = texto(servicio("simulado").pdf(recarga, null));

        assertTrue(t.contains("5555555551"), t);
        assertTrue(t.contains("27/11/2026 13:00:00"), t);
        assertTrue(t.contains("SIMULADA"), t);
        assertTrue(t.contains("$0.00"), "comisión nula = $0.00: " + t);
        assertTrue(t.contains(FormatoTicket.SIN_DATO), t);
    }

    @Test
    @DisplayName("Sin fecha ni monto el ticket se genera con '—'")
    void sinFechaNiMonto() throws IOException {
        String t = texto(servicio("real").pdf(pago().fecha(null).monto(null).build(), "Ana"));

        assertTrue(t.contains(FormatoTicket.SIN_DATO), t);
    }

    @Test
    @DisplayName("Solo los pagos exitosos o rechazados tienen ticket")
    void soloExitosos() {
        when(transacciones.detalle("TXPEND", ana)).thenReturn(pago().upc("TXPEND")
                .estatus(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION).build());
        TicketServiceImpl s = servicio("real");

        ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class, () -> s.generar("TXPEND", ana));
        assertTrue(ex.getMessage().contains("PENDIENTE_CONFIRMACION"), ex.getMessage());
    }

    @Test
    @DisplayName("Pago rechazado: ticket con «Operación rechazada», UPC, fecha, código de GestoPago, motivo y aclaraciones")
    void rechazado() throws IOException {
        when(transacciones.detalle("TX12345678", ana)).thenReturn(pago().upc("TX12345678")
                .estatus(EstatusTransaccionEnum.RECHAZADA).servicio("Telcel").producto("Recarga Telcel $50")
                .referencia(null).telefono("5555555551").monto(new BigDecimal("50"))
                .codigoProveedor("-1").mensajeProveedor("Error en la transaccion").folio(null).build());
        when(usuarios.findById(5L)).thenReturn(Optional.empty());

        String t = texto(servicio("real").generar("TX12345678", ana));

        assertTrue(t.contains("OPERACIÓN RECHAZADA"), t);
        assertTrue(t.contains("Recarga Telcel $50"), "el concepto no repite el servicio: " + t);
        assertTrue(t.contains("$50.00") && t.contains("TX12345678") && t.contains("27/11/2026 12:30:05"), t);
        assertTrue(t.contains("-1") && t.contains("Error en la transaccion"), t);
        assertTrue(t.contains("800 123 4567") && t.contains("Aclaraciones"), t);
        assertFalse(t.contains("PAGO EXITOSO"), t);
    }

    @Test
    @DisplayName("Concepto del ticket: servicio + producto, solo servicio o el UPC")
    void concepto() throws IOException {
        assertTrue(texto(servicio("real").pdf(pago().servicio("CFE").producto("Pago de luz").build(), "Ana"))
                .contains("CFE - Pago de luz"));
        assertTrue(texto(servicio("real").pdf(pago().servicio("CFE").producto(" ").build(), "Ana")).contains("CFE"));
        assertTrue(texto(servicio("real").pdf(pago().servicio(null).producto(null).build(), "Ana"))
                .contains("Operación TXABC12345"));
        assertTrue(texto(servicio("real").pdf(pago().servicio(" ").producto("Recarga").build(), "Ana")).contains("Recarga"));
    }

    @Test
    @DisplayName("Sin titular registrado el ticket se genera igual")
    void sinTitular() throws IOException {
        when(transacciones.detalle("TXABC12345", ana)).thenReturn(pago().build());
        when(usuarios.findById(5L)).thenReturn(Optional.empty());

        assertTrue(texto(servicio("real").generar("TXABC12345", ana)).contains("Titular"));
    }

    @Test
    @DisplayName("Formatos: moneda en pesos, nombre completo y cuenta enmascarada")
    void formatos() {
        assertEquals("$0.50", FormatoTicket.moneda(new BigDecimal("0.5")));
        assertEquals(FormatoTicket.SIN_DATO, FormatoTicket.moneda(null));
        assertNull(FormatoTicket.nombreCompleto(null));
        assertEquals("Ana", FormatoTicket.nombreCompleto(UsuarioEntity.builder().nombre(" Ana ").build()));
        assertEquals("•••• 3456", FormatoTicket.cuentaEnmascarada("123456"));
        assertEquals(FormatoTicket.SIN_DATO, FormatoTicket.cuentaEnmascarada("123"));
        assertEquals(FormatoTicket.SIN_DATO, FormatoTicket.cuentaEnmascarada(null));
    }
}
