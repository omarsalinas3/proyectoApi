package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.CuentaEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.entity.transaccion.TransaccionEntity;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.TransaccionNoEncontradaException;
import com.proyecto.servicios.handler.transaccion.ConfirmTxHandler;
import com.proyecto.servicios.handler.transaccion.SendTxHandler;
import com.proyecto.servicios.model.common.PaginaResponse;
import com.proyecto.servicios.model.transaccion.request.HistorialTransaccionesRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.Impl.TransaccionServiceImpl;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Pruebas Unitarias - Historial y detalle de pagos")
class HistorialTransaccionesTest {

    private final TransaccionRepository transacciones = mock(TransaccionRepository.class);
    private final ProductoCatalogoRepository productos = mock(ProductoCatalogoRepository.class);
    private final TransaccionServiceImpl servicio = new TransaccionServiceImpl(mock(SendTxHandler.class), mock(ConfirmTxHandler.class),
            transacciones, productos, new EnriquecedorCatalogo("https://img.test"),
            mock(com.proyecto.servicios.service.CodigoVerificacionService.class));
    private final UsuarioAutenticado ana = new UsuarioAutenticado(7L, "ana", RolEnum.CLIENTE);

    private static TransaccionEntity pago(String upc, long usuarioId, String referencia) {
        return TransaccionEntity.builder().upc(upc).usuario(UsuarioEntity.builder().id(usuarioId).build())
                .cuenta(CuentaEntity.builder().numeroCuenta("4152000000000001").build())
                .idServicio(108).idProducto(205L).telefono(referencia == null ? "5555555551" : "1111111111")
                .referencia(referencia).monto(new BigDecimal("601.99")).estatus(EstatusTransaccionEnum.EXITOSA)
                .numAutorizacion("100024988").idTxGestoPago(291437188L).codigoRespuesta("01").build();
    }

    @Test
    @DisplayName("Historial: solo del cliente autenticado, con servicio, logotipo, referencia y folio")
    void historialDelCliente() {
        when(transacciones.findByUsuarioIdOrderByFechaCreacionDesc(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pago("TX1", 7L, "25720381")), PageRequest.of(0, 10), 1));
        when(productos.findAllById(List.of(205L))).thenReturn(List.of(ProductoCatalogoEntity.builder()
                .idProducto(205L).idServicio(108).servicio("CFE").producto("Pago CFE").idCatTipoServicio(5).build()));

        PaginaResponse<TransaccionHistorialResponse> pagina = servicio.historial(HistorialTransaccionesRequest.builder().build(), ana);

        assertEquals(1, pagina.getTotalElementos());
        TransaccionHistorialResponse r = pagina.getContenido().get(0);
        assertEquals("CFE", r.getServicio());
        assertEquals("Pago de servicios", r.getCategoria());
        assertEquals("https://img.test/servicios/108.png", r.getLogoUrl());
        assertEquals("25720381", r.getReferencia());
        assertNull(r.getTelefono(), "En un pago de servicio el teléfono es fijo y no se muestra");
        assertEquals("100024988", r.getFolio());
        assertNull(r.getNumCuenta(), "La cuenta solo va en el detalle");
        verify(transacciones).findByUsuarioIdOrderByFechaCreacionDesc(eq(7L), any(Pageable.class));
    }

    @Test
    @DisplayName("Filtro por estatus")
    void historialPorEstatus() {
        when(transacciones.findByUsuarioIdAndEstatusOrderByFechaCreacionDesc(eq(7L), eq(EstatusTransaccionEnum.RECHAZADA), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        servicio.historial(HistorialTransaccionesRequest.builder().estatus(EstatusTransaccionEnum.RECHAZADA).build(), ana);

        verify(transacciones, never()).findByUsuarioIdOrderByFechaCreacionDesc(anyLong(), any());
    }

    @Test
    @DisplayName("Detalle: incluye la cuenta; la operación de otro cliente responde como inexistente")
    void detalle() {
        when(transacciones.findByUpc("TX1")).thenReturn(Optional.of(pago("TX1", 7L, null)));
        when(transacciones.findByUpc("TX2")).thenReturn(Optional.of(pago("TX2", 8L, null)));

        TransaccionHistorialResponse propio = servicio.detalle("TX1", ana);

        assertEquals("4152000000000001", propio.getNumCuenta());
        assertEquals("5555555551", propio.getTelefono());
        assertEquals("01", propio.getCodigoProveedor());
        assertThrows(TransaccionNoEncontradaException.class, () -> servicio.detalle("TX2", ana));
    }

    @Test
    @DisplayName("El ejecutivo no tiene historial de pagos propio")
    void ejecutivo() {
        UsuarioAutenticado ejecutivo = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);
        HistorialTransaccionesRequest request = HistorialTransaccionesRequest.builder().build();

        assertThrows(AccesoDenegadoException.class, () -> servicio.historial(request, ejecutivo));
        verifyNoInteractions(transacciones);
    }
}
