package com.proyecto.servicios.controller;

import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.model.EliminaPersonaRequest;
import com.proyecto.servicios.model.PersonaResponse;
import com.proyecto.servicios.model.PersonasRequest;
import com.proyecto.servicios.model.cliente.request.CuentaBusquedaRequest;
import com.proyecto.servicios.model.cliente.request.DepositoRequest;
import com.proyecto.servicios.model.cliente.request.DosFactoresCodigoRequest;
import com.proyecto.servicios.model.cliente.request.LayawayClienteRequest;
import com.proyecto.servicios.model.cliente.response.ClienteResponse;
import com.proyecto.servicios.model.cliente.response.CuentaResponse;
import com.proyecto.servicios.model.cliente.response.DosFactoresResponse;
import com.proyecto.servicios.model.cliente.response.SaldoResponse;
import com.proyecto.servicios.model.common.PaginaResponse;
import com.proyecto.servicios.model.producto.response.ProductoListResponse;
import com.proyecto.servicios.model.referencia.request.VerificarReferenciaRequest;
import com.proyecto.servicios.model.transaccion.request.ConfirmarTransaccionRequest;
import com.proyecto.servicios.model.transaccion.request.DetalleTransaccionRequest;
import com.proyecto.servicios.model.transaccion.request.HistorialTransaccionesRequest;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.security.ControlAcceso;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.AuthService;
import com.proyecto.servicios.service.CuentaService;
import com.proyecto.servicios.service.DosFactoresService;
import com.proyecto.servicios.service.LayawayClienteService;
import com.proyecto.servicios.service.PersonaService;
import com.proyecto.servicios.service.ProductoService;
import com.proyecto.servicios.service.ReferenciaService;
import com.proyecto.servicios.service.TransaccionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Controladores: endpoints que solo delegan en el servicio")
class ControladoresRestantesTest {

    private static final UsuarioAutenticado ANA = new UsuarioAutenticado(1L, "ana", RolEnum.CLIENTE);

    private final ControlAcceso controlAcceso = mock(ControlAcceso.class);

    @Test
    @DisplayName("Transacciones: enviar, confirmar, historial y detalle con el usuario del token")
    void transacciones() {
        when(controlAcceso.usuarioActual()).thenReturn(ANA);
        TransaccionService servicio = mock(TransaccionService.class);
        TransaccionController controller = new TransaccionController(servicio, controlAcceso,
                mock(com.proyecto.servicios.service.TicketService.class));
        TransaccionResponse tx = TransaccionResponse.builder().upc("UPC1").mensajeProveedor("Aplicada").build();
        TransaccionRequest request = TransaccionRequest.builder().build();
        when(servicio.enviar(request, ANA)).thenReturn(tx);
        when(servicio.confirmar("UPC1", ANA)).thenReturn(tx);

        assertEquals(201, controller.enviar(request).getStatusCode().value());
        assertEquals(tx, controller.confirmar(ConfirmarTransaccionRequest.builder().upc("UPC1").build()).getBody().getDatos());
        assertEquals(200, controller.historial(new HistorialTransaccionesRequest()).getStatusCode().value());
        assertEquals(200, controller.detalle(new DetalleTransaccionRequest()).getStatusCode().value());
        verify(servicio).historial(any(), any());
        verify(servicio).detalle(any(), any());
    }

    @Test
    @DisplayName("Referencias: verifica con el usuario del token")
    void referencias() {
        when(controlAcceso.usuarioActual()).thenReturn(ANA);
        ReferenciaService servicio = mock(ReferenciaService.class);
        VerificarReferenciaRequest request = VerificarReferenciaRequest.builder().build();

        assertEquals(200, new ReferenciaController(servicio, controlAcceso).verificar(request).getStatusCode().value());
        verify(servicio).verificar(request, ANA);
    }

    @ParameterizedTest
    @CsvSource({"1,201", "2,200", "3,200"})
    @DisplayName("Layaway: el alta es pública; actualizar y dar de baja validan el acceso al cliente")
    void layaway(int bandera, int status) {
        LayawayClienteService servicio = mock(LayawayClienteService.class);
        LayawayClienteRequest request = LayawayClienteRequest.builder().bandera(bandera).clienteId(5L).build();
        when(servicio.procesarOperacionCliente(request)).thenReturn(ClienteResponse.builder().id(5L).build());

        assertEquals(status, new LayawayClienteController(servicio, controlAcceso).procesarCliente(request)
                .getStatusCode().value());
        verify(controlAcceso, bandera == 1 ? never() : org.mockito.Mockito.times(1)).validarAccesoCliente(5L);
    }

    @Test
    @DisplayName("Personas: crear, actualizar y eliminar")
    void personas() {
        PersonaService servicio = mock(PersonaService.class);
        PersonaController controller = new PersonaController(servicio);
        PersonasRequest request = new PersonasRequest();
        when(servicio.creaPersona(request)).thenReturn(new PersonaResponse());

        assertEquals(200, controller.crearPersona(request).getStatusCode().value());
        assertEquals(200, controller.actualizaPersona(request).getStatusCode().value());
        assertEquals(200, controller.eliminaPersona(new EliminaPersonaRequest()).getStatusCode().value());
    }

    @Test
    @DisplayName("2FA: activar y confirmar para el usuario del token")
    void dosFactores() {
        when(controlAcceso.usuarioActual()).thenReturn(ANA);
        DosFactoresService servicio = mock(DosFactoresService.class);
        AuthController controller = new AuthController(mock(AuthService.class), servicio, controlAcceso);
        when(servicio.iniciarActivacion(ANA)).thenReturn(DosFactoresResponse.builder().build());

        assertEquals(200, controller.activarDosFactores().getStatusCode().value());
        DosFactoresCodigoRequest codigo = new DosFactoresCodigoRequest();
        codigo.setCodigo("123456");
        assertEquals(200, controller.confirmarDosFactores(codigo).getStatusCode().value());
        verify(servicio).confirmarActivacion(ANA, "123456");
    }

    @Test
    @DisplayName("Cuentas: búsqueda con y sin resultados y depósito del ejecutivo")
    void cuentas() {
        CuentaService servicio = mock(CuentaService.class);
        CuentaController controller = new CuentaController(servicio, controlAcceso);
        CuentaBusquedaRequest filtros = CuentaBusquedaRequest.builder().build();
        when(controlAcceso.limitarBusquedaCuentas(filtros)).thenReturn(filtros);
        when(servicio.buscar(filtros))
                .thenReturn(PaginaResponse.<CuentaResponse>builder().totalElementos(0).contenido(List.of()).build())
                .thenReturn(PaginaResponse.<CuentaResponse>builder().totalElementos(2).contenido(List.of()).build());

        assertTrue(controller.buscarCuentas(filtros).getBody().getMensaje().contains("No se encontraron"));
        assertTrue(controller.buscarCuentas(filtros).getBody().getMensaje().contains("2 cuenta(s)"));

        DepositoRequest deposito = DepositoRequest.builder().numeroCuenta("4152000000000001").monto(BigDecimal.TEN).build();
        when(servicio.depositar("4152000000000001", BigDecimal.TEN)).thenReturn(SaldoResponse.builder().build());
        assertEquals(200, controller.depositar(deposito).getStatusCode().value());
        verify(controlAcceso).validarRolEjecutivo();
    }

    @ParameterizedTest
    @CsvSource({"SIN_DATOS_EN_CACHE,,204", "EXITO,204,204", "EXITO,1,204", "EXITO,0,200", "EXITO,,200"})
    @DisplayName("Productos: la consulta desde caché responde 204 cuando no hay datos")
    void productos(CodigoRespuestaEnum codigoRespuesta, Integer codigo, int status) {
        ProductoService servicio = mock(ProductoService.class);
        ProductoController controller = new ProductoController(servicio, "simulado");
        when(servicio.consultarDesdeCacheOBaseDeDatos(null))
                .thenReturn(ProductoListResponse.builder().codigoRespuesta(codigoRespuesta).codigo(codigo).build());
        when(servicio.consultarProductosParaFrontend()).thenReturn(ProductoListResponse.builder().build());

        assertEquals(status, controller.consultarDesdeCachePorFiltros(null).getStatusCode().value());
        assertEquals(200, controller.obtenerProductosParaFrontend().getStatusCode().value());
        assertEquals("SIMULADO", controller.obtenerProductosParaFrontend().getBody().getModoProveedor());
    }
}
