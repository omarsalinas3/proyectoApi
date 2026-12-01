package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.entity.cliente.CuentaEntity;
import com.proyecto.servicios.entity.cliente.SaldoEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.entity.gestopago.GestoPagoToken;
import com.proyecto.servicios.entity.transaccion.TransaccionEntity;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.ClienteInactivoException;
import com.proyecto.servicios.exception.SaldoInsuficienteException;
import com.proyecto.servicios.exception.TokenGestoPagoException;
import com.proyecto.servicios.exception.TransaccionNoEncontradaException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResultado;
import com.proyecto.servicios.model.gestopago.SendTxPayload;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.repositorys.cliente.CuentaRepository;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import com.proyecto.servicios.service.DosFactoresService;
import com.proyecto.servicios.service.GestoPagoTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Handlers del flujo de transacción: registro, confirmación y pasos simples")
class RegistroYConfirmacionTest {

    private static final Instant AHORA = Instant.parse("2026-11-19T18:00:00Z");
    private static final Clock RELOJ = Clock.fixed(AHORA, ZoneOffset.UTC);
    private static final UsuarioAutenticado ANA = new UsuarioAutenticado(1L, "ana", RolEnum.CLIENTE);
    private static final UsuarioAutenticado EJECUTIVO = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);

    @Mock
    private CuentaRepository cuentaRepository;
    @Mock
    private TransaccionRepository transaccionRepository;
    @Mock
    private org.springframework.context.ApplicationEventPublisher eventos;

    private RegistroTransaccion registro;

    @BeforeEach
    void setUp() {
        registro = new RegistroTransaccion(cuentaRepository, transaccionRepository, RELOJ, eventos);
    }

    // ─────────────────────────────
    // RegistroTransaccion
    // ─────────────────────────────

    @Test
    @DisplayName("Reservar: retiene el monto, registra la transacción PENDIENTE y guarda su id en el contexto")
    void reservar() {
        CuentaEntity cuenta = cuenta("ACTIVA", "100.00", saldo("100.00", "0.00", "100.00"));
        when(cuentaRepository.findByNumeroCuentaParaActualizar("4152000000000001")).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.save(any(TransaccionEntity.class))).thenAnswer(i -> {
            TransaccionEntity tx = i.getArgument(0);
            tx.setId(40L);
            return tx;
        });
        ContextoTransaccion contexto = contextoConPayload("10.004");

        registro.reservar(contexto);

        assertEquals(40L, contexto.getTransaccionId());
        assertEquals(new BigDecimal("90.00"), cuenta.getSaldoDisponible());
        assertEquals(new BigDecimal("90.00"), cuenta.getSaldo().getSaldoDisponible());
        assertEquals(new BigDecimal("10.00"), cuenta.getSaldo().getSaldoRetenido());
        ArgumentCaptor<TransaccionEntity> captor = ArgumentCaptor.forClass(TransaccionEntity.class);
        verify(transaccionRepository).save(captor.capture());
        TransaccionEntity tx = captor.getValue();
        assertEquals(EstatusTransaccionEnum.PENDIENTE, tx.getEstatus());
        assertEquals("UPC1", tx.getUpc());
        assertEquals(new BigDecimal("10.00"), tx.getMonto());
        assertEquals(OffsetDateTime.now(RELOJ), tx.getFechaEnvio());
        assertEquals("{json}", tx.getPayloadEnviado());
    }

    @Test
    @DisplayName("Reservar en una cuenta sin registro de saldo solo descuenta el disponible")
    void reservarSinSaldo() {
        CuentaEntity cuenta = cuenta("ACTIVA", "50.00", null);
        when(cuentaRepository.findByNumeroCuentaParaActualizar("4152000000000001")).thenReturn(Optional.of(cuenta));
        when(transaccionRepository.save(any(TransaccionEntity.class))).thenAnswer(i -> i.getArgument(0));

        registro.reservar(contextoConPayload("20"));

        assertEquals(new BigDecimal("30.00"), cuenta.getSaldoDisponible());
    }

    @Test
    @DisplayName("Reservar: cuenta desaparecida, inactiva o sin saldo suficiente")
    void reservarRechazos() {
        ContextoTransaccion contexto = contextoConPayload("10");
        when(cuentaRepository.findByNumeroCuentaParaActualizar("4152000000000001")).thenReturn(Optional.empty());
        assertThrows(ClienteInactivoException.class, () -> registro.reservar(contexto));

        when(cuentaRepository.findByNumeroCuentaParaActualizar("4152000000000001"))
                .thenReturn(Optional.of(cuenta("CANCELADA", "100.00", null)));
        assertThrows(ClienteInactivoException.class, () -> registro.reservar(contexto));

        when(cuentaRepository.findByNumeroCuentaParaActualizar("4152000000000001"))
                .thenReturn(Optional.of(cuenta("ACTIVA", "5.00", null)));
        assertThrows(SaldoInsuficienteException.class, () -> registro.reservar(contexto));
        verifyNoInteractions(transaccionRepository);
    }

    @Test
    @DisplayName("Exitosa: descuenta el retenido y el saldo actual y guarda la respuesta del proveedor")
    void registrarExitosa() {
        TransaccionEntity tx = transaccion(saldo("100.00", "10.00", "90.00"));
        GestoPagoTxResultado resultado = GestoPagoTxResultado.builder().codigo("01").texto("Aplicada").idTx(123L)
                .numAutorizacion("AUT-1").comision(new BigDecimal("1.5")).fecha("2026-11-19").referencia("REF")
                .pin("PIN1").build();

        TransaccionResponse r = registro.registrarExitosa(9L, resultado, "<xml/>");

        assertEquals(EstatusTransaccionEnum.EXITOSA, r.getEstatus());
        assertEquals(new BigDecimal("0.00"), tx.getCuenta().getSaldo().getSaldoRetenido());
        assertEquals(new BigDecimal("90.00"), tx.getCuenta().getSaldo().getSaldoActual());
        assertEquals(123L, r.getIdTransaccionProveedor());
        assertEquals("AUT-1", r.getNumeroAutorizacion());
        assertEquals(new BigDecimal("1.50"), tx.getComision());
        assertEquals("<xml/>", tx.getRespuestaGestoPago());
        assertEquals("REF", r.getReferencia());
        assertEquals("PIN1", r.getPin());
        // El ticket se envía por correo cuando el pago queda exitoso
        verify(eventos).publishEvent(new PagoFinalizadoEvent(tx.getId()));
        assertEquals("2026-11-19", r.getFechaProveedor());
        verify(cuentaRepository).findByIdParaActualizar(3L);
    }

    @Test
    @DisplayName("Exitosa sin saldo detallado ni datos opcionales del proveedor")
    void registrarExitosaSinDatosOpcionales() {
        TransaccionEntity tx = transaccion(null);
        GestoPagoTxResultado resultado = GestoPagoTxResultado.builder().codigo("01").idTx(0L)
                .numAutorizacion("-1").texto("x".repeat(700)).build();

        TransaccionResponse r = registro.registrarExitosa(9L, resultado, null);

        assertNull(tx.getIdTxGestoPago());
        assertNull(tx.getNumAutorizacion());
        assertNull(tx.getComision());
        assertEquals(com.proyecto.servicios.util.MensajeProveedor.MAXIMO, tx.getMensajeRespuesta().length());
        assertNull(r.getReferencia());
    }

    @Test
    @DisplayName("Rechazada: libera la retención; sin resultado solo guarda el XML")
    void registrarRechazada() {
        TransaccionEntity conSaldo = transaccion(saldo("100.00", "10.00", "90.00"));

        TransaccionResponse r = registro.registrarRechazada(9L, null, "<xml/>");

        assertEquals(EstatusTransaccionEnum.RECHAZADA, r.getEstatus());
        assertEquals(new BigDecimal("100.00"), conSaldo.getCuenta().getSaldoDisponible());
        assertEquals(new BigDecimal("100.00"), conSaldo.getCuenta().getSaldo().getSaldoDisponible());
        assertEquals(new BigDecimal("0.00"), conSaldo.getCuenta().getSaldo().getSaldoRetenido());
        assertNull(r.getCodigoProveedor());
        assertNull(r.getFechaProveedor());
        assertNull(r.getPin());

        TransaccionEntity sinSaldo = transaccion(null);
        registro.registrarRechazada(9L, GestoPagoTxResultado.builder().codigo("02").build(), null);
        assertEquals(new BigDecimal("100.00"), sinSaldo.getCuenta().getSaldoDisponible());
        assertEquals("02", sinSaldo.getCodigoRespuesta());
    }

    @Test
    @DisplayName("Pendiente de confirmación: conserva la retención")
    void registrarPendiente() {
        TransaccionEntity tx = transaccion(null);

        TransaccionResponse r = registro.registrarPendiente(9L, GestoPagoTxResultado.builder().codigo("82").build(), "<x/>");

        assertEquals(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION, r.getEstatus());
        assertEquals(new BigDecimal("90.00"), tx.getCuenta().getSaldoDisponible());
    }

    @Test
    @DisplayName("Transacción inexistente al registrar o al buscar por UPC")
    void transaccionInexistente() {
        when(transaccionRepository.findById(9L)).thenReturn(Optional.empty());
        when(transaccionRepository.findByUpc("NO")).thenReturn(Optional.empty());
        GestoPagoTxResultado resultado = GestoPagoTxResultado.builder().codigo("01").build();

        assertThrows(TransaccionNoEncontradaException.class, () -> registro.registrarExitosa(9L, resultado, null));
        assertThrows(TransaccionNoEncontradaException.class, () -> registro.registrarPendiente(9L, resultado, null));
        assertThrows(TransaccionNoEncontradaException.class, () -> registro.buscarPorUpc("NO"));
    }

    @Test
    @DisplayName("Buscar por UPC inicializa usuario y cuenta")
    void buscarPorUpc() {
        TransaccionEntity tx = TransaccionEntity.builder().upc("UPC1")
                .usuario(UsuarioEntity.builder().id(1L).build())
                .cuenta(CuentaEntity.builder().numeroCuenta("4152000000000001").build()).build();
        when(transaccionRepository.findByUpc("UPC1")).thenReturn(Optional.of(tx));

        assertSame(tx, registro.buscarPorUpc("UPC1"));
    }

    // ─────────────────────────────
    // ConfirmTxHandler
    // ─────────────────────────────

    @Nested
    @DisplayName("ConfirmTxHandler")
    class Confirmacion {

        @Mock
        private RegistroTransaccion registroMock;
        @Mock
        private CifradoPeticionHandler cifrado;
        @Mock
        private TokenHandler token;
        @Mock
        private EnvioTransaccionHandler envio;
        @Mock
        private ResultadoTransaccionHandler resultado;

        private ConfirmTxHandler handler;

        @BeforeEach
        void setUp() {
            handler = new ConfirmTxHandler(registroMock, cifrado, token, envio, resultado, RELOJ, 62);
        }

        @Test
        @DisplayName("Dentro de la ventana: cifra, obtiene token, consulta confirmTx e interpreta el resultado")
        void confirma() {
            TransaccionEntity tx = pendiente(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION, AHORA.minusSeconds(120), null);
            when(registroMock.buscarPorUpc("UPC1")).thenReturn(tx);

            handler.ejecutar("UPC1", ANA);

            InOrder orden = inOrder(cifrado, token, envio, resultado);
            orden.verify(cifrado).manejar(any());
            orden.verify(token).manejar(any());
            orden.verify(envio).confirmar(any());
            orden.verify(resultado).manejarConfirmacion(any());
        }

        @Test
        @DisplayName("El ejecutivo confirma cualquier transacción; sin fecha de envío usa la de creación")
        void ejecutivoYFechaDeCreacion() {
            TransaccionEntity tx = pendiente(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION, null, AHORA.minusSeconds(3600));
            tx.getUsuario().setId(99L);
            when(registroMock.buscarPorUpc("UPC1")).thenReturn(tx);

            handler.ejecutar("UPC1", EJECUTIVO);

            verify(envio).confirmar(any());
        }

        @Test
        @DisplayName("UPC de otro cliente responde como inexistente")
        void upcAjeno() {
            TransaccionEntity tx = pendiente(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION, AHORA.minusSeconds(120), null);
            tx.getUsuario().setId(99L);
            when(registroMock.buscarPorUpc("UPC1")).thenReturn(tx);

            assertThrows(TransaccionNoEncontradaException.class, () -> handler.ejecutar("UPC1", ANA));
        }

        @Test
        @DisplayName("Transacción en proceso, ya resuelta, demasiado pronto o con más de 24 h")
        void fueraDeVentanaOEstatus() {
            when(registroMock.buscarPorUpc("A")).thenReturn(pendiente(EstatusTransaccionEnum.PENDIENTE, AHORA, null));
            when(registroMock.buscarPorUpc("B")).thenReturn(pendiente(EstatusTransaccionEnum.EXITOSA, AHORA, null));
            when(registroMock.buscarPorUpc("C")).thenReturn(
                    pendiente(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION, AHORA.minusSeconds(10), null));
            when(registroMock.buscarPorUpc("D")).thenReturn(
                    pendiente(EstatusTransaccionEnum.PENDIENTE_CONFIRMACION, AHORA.minusSeconds(25 * 3600), null));

            assertTrue(assertThrows(ValidacionNegocioException.class, () -> handler.ejecutar("A", ANA))
                    .getMessage().contains("se está procesando"));
            assertTrue(assertThrows(ValidacionNegocioException.class, () -> handler.ejecutar("B", ANA))
                    .getMessage().contains("ya está resuelta"));
            assertTrue(assertThrows(ValidacionNegocioException.class, () -> handler.ejecutar("C", ANA))
                    .getMessage().contains("intente en 53 segundos"));
            assertTrue(assertThrows(ValidacionNegocioException.class, () -> handler.ejecutar("D", ANA))
                    .getMessage().contains("más de 24 horas"));
            verifyNoInteractions(envio);
        }

        private TransaccionEntity pendiente(EstatusTransaccionEnum estatus, Instant envio, Instant creacion) {
            return TransaccionEntity.builder().id(5L).upc("UPC1").estatus(estatus).payloadEnviado("{json}")
                    .usuario(UsuarioEntity.builder().id(1L).build())
                    .fechaEnvio(envio != null ? OffsetDateTime.ofInstant(envio, ZoneOffset.UTC) : null)
                    .fechaCreacion(creacion != null ? OffsetDateTime.ofInstant(creacion, ZoneOffset.UTC) : null)
                    .build();
        }
    }

    // ─────────────────────────────
    // Pasos simples
    // ─────────────────────────────

    @Test
    @DisplayName("Token: vigente, renovado y ausente o vacío")
    void tokenHandler() {
        GestoPagoTokenService servicio = mock(GestoPagoTokenService.class);
        TokenHandler handler = new TokenHandler(servicio, 83, "GPS83");
        when(servicio.obtenerTokenActivo(83, "GPS83"))
                .thenReturn(Optional.of(token("tok-1")))
                .thenReturn(Optional.of(token("tok-2")))
                .thenReturn(Optional.of(token(" ")))
                .thenReturn(Optional.empty());
        ContextoTransaccion contexto = new ContextoTransaccion(null, ANA);

        handler.manejar(contexto);
        assertEquals("tok-1", contexto.getToken());
        handler.renovar(contexto);
        assertEquals("tok-2", contexto.getToken());
        verify(servicio).renovarToken();
        assertThrows(TokenGestoPagoException.class, handler::tokenVigente);
        assertThrows(TokenGestoPagoException.class, handler::tokenVigente);
    }

    @Test
    @DisplayName("Cifrado: random con el reloj y payload cifrado")
    void cifradoHandler() {
        GestoPagoCifrador cifrador = mock(GestoPagoCifrador.class);
        when(cifrador.cifrar("{json}")).thenReturn("cifrado");
        ContextoTransaccion contexto = new ContextoTransaccion(null, ANA);
        contexto.setPayloadJson("{json}");

        new CifradoPeticionHandler(cifrador, RELOJ).manejar(contexto);

        assertEquals(String.valueOf(AHORA.toEpochMilli()), contexto.getRandom());
        assertEquals("cifrado", contexto.getPeticionCifrada());
    }

    @Test
    @DisplayName("2FA: valida el código del cliente")
    void dosFactoresHandler() {
        DosFactoresService servicio = mock(DosFactoresService.class);
        ContextoTransaccion contexto = new ContextoTransaccion(
                TransaccionRequest.builder().codigo2fa("123456").build(), ANA);
        contexto.setClienteId(1L);

        new DosFactoresHandler(servicio, mock(com.proyecto.servicios.service.CodigoVerificacionService.class)).manejar(contexto);

        verify(servicio).validarCodigo(1L, "123456");
    }

    @Test
    @DisplayName("Cliente activo: titular con cuenta ACTIVA deja los datos en el contexto")
    void clienteActivo() {
        CuentaEntity cuenta = cuenta("ACTIVA", "80.00", null);
        when(cuentaRepository.findByNumeroCuenta("4152000000000001")).thenReturn(Optional.of(cuenta));
        ContextoTransaccion contexto = new ContextoTransaccion(
                TransaccionRequest.builder().numCuenta("4152000000000001").build(), ANA);

        new ClienteActivoHandler(cuentaRepository).manejar(contexto);

        assertEquals(1L, contexto.getClienteId());
        assertEquals(3L, contexto.getCuentaId());
        assertEquals(new BigDecimal("80.00"), contexto.getSaldoDisponibleInicial());
    }

    @Test
    @DisplayName("Cliente activo: ejecutivo, cuenta ajena o sin titular, cliente de baja y cuenta no activa")
    void clienteActivoRechazos() {
        ClienteActivoHandler handler = new ClienteActivoHandler(cuentaRepository);
        TransaccionRequest request = TransaccionRequest.builder().numCuenta("4152000000000001").build();
        ContextoTransaccion delEjecutivo = new ContextoTransaccion(request, EJECUTIVO);
        ContextoTransaccion deAna = new ContextoTransaccion(request, ANA);
        assertThrows(AccesoDenegadoException.class, () -> handler.manejar(delEjecutivo));

        CuentaEntity ajena = cuenta("ACTIVA", "1", null);
        ajena.getUsuario().setId(2L);
        CuentaEntity sinTitular = cuenta("ACTIVA", "1", null);
        sinTitular.setUsuario(null);
        CuentaEntity deBaja = cuenta("ACTIVA", "1", null);
        deBaja.getUsuario().setActivo(false);
        CuentaEntity cancelada = cuenta("CANCELADA", "1", null);
        when(cuentaRepository.findByNumeroCuenta("4152000000000001"))
                .thenReturn(Optional.of(ajena), Optional.of(sinTitular), Optional.of(deBaja), Optional.of(cancelada));

        assertThrows(AccesoDenegadoException.class, () -> handler.manejar(deAna));
        assertThrows(AccesoDenegadoException.class, () -> handler.manejar(deAna));
        assertThrows(ClienteInactivoException.class, () -> handler.manejar(deAna));
        assertTrue(assertThrows(ClienteInactivoException.class, () -> handler.manejar(deAna))
                .getMessage().contains("CANCELADA"));
    }

    // ─────────────────────────────
    // AUXILIARES
    // ─────────────────────────────

    private static GestoPagoToken token(String valor) {
        GestoPagoToken token = new GestoPagoToken();
        token.setToken(valor);
        return token;
    }

    private static SaldoEntity saldo(String actual, String retenido, String disponible) {
        return SaldoEntity.builder().saldoActual(new BigDecimal(actual)).saldoRetenido(new BigDecimal(retenido))
                .saldoDisponible(new BigDecimal(disponible)).build();
    }

    private static CuentaEntity cuenta(String estatus, String disponible, SaldoEntity saldo) {
        return CuentaEntity.builder().id(3L).numeroCuenta("4152000000000001").estatus(estatus)
                .saldoDisponible(new BigDecimal(disponible)).saldo(saldo)
                .usuario(UsuarioEntity.builder().id(1L).activo(true).build()).build();
    }

    private static ContextoTransaccion contextoConPayload(String monto) {
        ContextoTransaccion contexto = new ContextoTransaccion(TransaccionRequest.builder()
                .numCuenta("4152000000000001").monto(new BigDecimal(monto)).build(), ANA);
        contexto.setPayload(SendTxPayload.builder().upc("UPC1").idServicio(133).idProducto(582L)
                .telefono("5555555551").horaLocal("20261119120000").unidad("PESOS").build());
        contexto.setPayloadJson("{json}");
        contexto.setPeticionCifrada("cifrado");
        return contexto;
    }

    /** Transacción de $10.00 ya retenida en una cuenta con $90.00 disponibles. */
    private TransaccionEntity transaccion(SaldoEntity saldo) {
        TransaccionEntity tx = TransaccionEntity.builder().id(9L).upc("UPC1").monto(new BigDecimal("10.00"))
                .cuenta(cuenta("ACTIVA", "90.00", saldo)).build();
        when(transaccionRepository.findById(9L)).thenReturn(Optional.of(tx));
        return tx;
    }
}
