package com.proyecto.servicios;

import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.entity.gestopago.GestoPagoToken;
import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.ReferenciaNoVerificadaException;
import com.proyecto.servicios.exception.TransaccionPendienteException;
import com.proyecto.servicios.exception.TransaccionRechazadaException;
import com.proyecto.servicios.handler.transaccion.ContextoTransaccion;
import com.proyecto.servicios.handler.transaccion.ReferenciaVerificadaHandler;
import com.proyecto.servicios.handler.transaccion.RegistroTransaccion;
import com.proyecto.servicios.handler.transaccion.ResultadoTransaccionHandler;
import com.proyecto.servicios.mapper.ClienteMapper;
import com.proyecto.servicios.model.cliente.dto.CuentaDTO;
import com.proyecto.servicios.model.cliente.request.ClienteBusquedaRequest;
import com.proyecto.servicios.model.cliente.request.CuentaBusquedaRequest;
import com.proyecto.servicios.model.cliente.request.LayawayClienteRequest;
import com.proyecto.servicios.model.cliente.response.ClienteResponse;
import com.proyecto.servicios.model.cliente.response.LoginResponse;
import com.proyecto.servicios.model.common.RespuestaApi;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResultado;
import com.proyecto.servicios.model.producto.dto.ProductoItemDTO;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.transaccion.VerificacionReferenciaRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.security.tls.ProtocolosTlsSocketFactory;
import com.proyecto.servicios.service.BiometricService;
import com.proyecto.servicios.service.Impl.AuthServiceImpl;
import com.proyecto.servicios.service.Impl.BiometricServiceImpl;
import com.proyecto.servicios.service.Impl.GestoPagoTokenServiceImpl;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.repositorys.gestopago.GestoPagoTokenRepository;
import com.proyecto.servicios.util.CryptoService;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import com.proyecto.servicios.util.OcultadorDatosSensibles;
import com.proyecto.servicios.util.PatronesValidacion;
import com.proyecto.servicios.validation.SinCamposNoPermitidosValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.util.ReflectionTestUtils;

import javax.net.ssl.SSLSocketFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Ramas de validaciones y reglas pequeñas repartidas en varias clases (cada caso documenta la regla que fija).
 */
@DisplayName("Pruebas Unitarias - Reglas y validaciones (ramas restantes)")
class RamasRestantesTest {

    @Nested
    @DisplayName("Validaciones de las peticiones")
    class Peticiones {

        @Test
        @DisplayName("Transacción: basta el teléfono o la referencia; en blanco no cuentan")
        void telefonoOReferencia() {
            assertTrue(TransaccionRequest.builder().telefono("5555555551").build().isTelefonoOReferencia());
            assertTrue(TransaccionRequest.builder().telefono(" ").referencia("123").build().isTelefonoOReferencia());
            assertFalse(TransaccionRequest.builder().telefono(" ").referencia(" ").build().isTelefonoOReferencia());
            assertFalse(TransaccionRequest.builder().build().isTelefonoOReferencia());
        }

        @Test
        @DisplayName("Layaway: clienteId obligatorio solo para actualizar (2) y eliminar (3)")
        void clienteIdSegunBandera() {
            assertTrue(LayawayClienteRequest.builder().build().isClienteIdPresenteSiSeRequiere());
            assertTrue(LayawayClienteRequest.builder().bandera(1).build().isClienteIdPresenteSiSeRequiere());
            assertTrue(LayawayClienteRequest.builder().bandera(2).clienteId(5L).build().isClienteIdPresenteSiSeRequiere());
            assertFalse(LayawayClienteRequest.builder().bandera(3).build().isClienteIdPresenteSiSeRequiere());
        }

        @Test
        @DisplayName("Búsqueda de clientes: el rango de fechas es válido si falta un extremo o si desde ≤ hasta")
        void rangoDeFechas() {
            LocalDate hoy = LocalDate.of(2026, 11, 26);
            assertTrue(ClienteBusquedaRequest.builder().fechaRegistroHasta(hoy).build().isRangoFechaRegistroValido());
            assertTrue(ClienteBusquedaRequest.builder().fechaRegistroDesde(hoy).build().isRangoFechaRegistroValido());
            assertTrue(ClienteBusquedaRequest.builder().fechaRegistroDesde(hoy).fechaRegistroHasta(hoy).build().isRangoFechaRegistroValido());
            assertFalse(ClienteBusquedaRequest.builder().fechaRegistroDesde(hoy.plusDays(1)).fechaRegistroHasta(hoy).build()
                    .isRangoFechaRegistroValido());
        }

        @Test
        @DisplayName("Sin campos no permitidos (mapa nulo o vacío) la petición es válida")
        void sinCamposNoPermitidos() {
            SinCamposNoPermitidosValidator validador = new SinCamposNoPermitidosValidator();
            assertTrue(validador.isValid(null, null));
            assertTrue(validador.isValid(Map.of(), null));
        }

        @Test
        @DisplayName("Una cuenta es del cliente solo si coincide el número; sin cliente, cuenta o número no lo es")
        void esCuentaDe() {
            ClienteResponse conCuenta = ClienteResponse.builder().cuenta(CuentaDTO.builder().numeroCuenta("123").build()).build();
            assertTrue(PatronesValidacion.esCuentaDe(conCuenta, "123"));
            assertFalse(PatronesValidacion.esCuentaDe(conCuenta, "999"));
            assertFalse(PatronesValidacion.esCuentaDe(conCuenta, null));
            assertFalse(PatronesValidacion.esCuentaDe(ClienteResponse.builder().build(), "123"));
            assertFalse(PatronesValidacion.esCuentaDe(null, "123"));
        }
    }

    @Nested
    @DisplayName("Utilidades")
    class Utilidades {

        @Test
        @DisplayName("Respuesta de error con mapa de errores vacío no envía la propiedad errores")
        void erroresVacios() {
            RespuestaApi<Void> r = RespuestaApi.error(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO, "x", Map.of());
            assertNull(r.getErrores());
            assertEquals(Map.of("campo", "msg"),
                    RespuestaApi.error(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO, "x", Map.of("campo", "msg")).getErrores());
        }

        @Test
        @DisplayName("Describir un error nulo devuelve texto vacío")
        void describirNulo() {
            assertEquals("", OcultadorDatosSensibles.describir(null));
        }

        @Test
        @DisplayName("El enriquecedor ignora productos sin id para el mapa de consultas y no falla con lista nula")
        void enriquecedorSinIds() {
            EnriquecedorCatalogo enriquecedor = new EnriquecedorCatalogo("https://img.test/");
            List<ProductoItemDTO> productos = new ArrayList<>(List.of(
                    ProductoItemDTO.builder().idServicio(9).tipoFront(2).build(),
                    ProductoItemDTO.builder().idProducto(1L).tipoFront(4).build(),
                    ProductoItemDTO.builder().idServicio(9).tipoFront(4).build()));

            enriquecedor.enriquecer(productos);

            assertFalse(productos.get(0).getVerificacionEnLinea());
            assertEquals("https://img.test/servicios/9.png", productos.get(0).getLogoUrl());
            assertNull(enriquecedor.enriquecer(null));
        }

        @Test
        @DisplayName("Sin protocolos TLS (nulo) no se puede crear el canal")
        void protocolosNulos() {
            SSLSocketFactory base = mock(SSLSocketFactory.class);
            assertThrows(IllegalArgumentException.class, () -> new ProtocolosTlsSocketFactory(base, null));
        }

        @Test
        @DisplayName("Nombre completo sin apellido paterno ni segundo nombre")
        void nombreSinApellidoPaterno() {
            ClienteMapper mapper = Mappers.getMapper(ClienteMapper.class);
            assertEquals("Ana Gómez", mapper.construirNombreCompleto(
                    UsuarioEntity.builder().nombre("Ana").apellidoMaterno("Gómez").build()));
        }
    }

    @Nested
    @DisplayName("Servicios")
    class Servicios {

        @Test
        @DisplayName("Biometría: similitud por debajo del umbral rechaza; escalar sin enrolamiento rechaza")
        void biometriaRechazos() {
            CryptoService crypto = mock(CryptoService.class);
            when(crypto.decrypt("vec")).thenReturn("1,0");
            BiometricService servicio = new BiometricServiceImpl(crypto);

            assertFalse(servicio.verificarBiometriaFacial(List.of(BigDecimal.ZERO, BigDecimal.ONE), null, "vec", null, 0.8));
            assertFalse(servicio.verificarBiometriaFacial(null, BigDecimal.ONE, null, null, null));
        }

        @Test
        @DisplayName("Token de GestoPago: sin registro en la BD se renueva y se relee")
        void tokenInexistente() {
            GestoPagoTokenRepository repo = mock(GestoPagoTokenRepository.class);
            com.proyecto.servicios.client.GestoPagoAuthClient auth = mock(com.proyecto.servicios.client.GestoPagoAuthClient.class);
            GestoPagoTokenServiceImpl servicio = new GestoPagoTokenServiceImpl(auth, repo,
                    Mappers.getMapper(com.proyecto.servicios.mapper.GestoPagoTokenMapper.class));
            GestoPagoToken guardado = new GestoPagoToken();
            when(repo.findByIdDistribuidorAndCodigoDispositivo(1, "D")).thenReturn(Optional.empty()).thenReturn(Optional.of(guardado));

            assertSame(guardado, servicio.obtenerTokenActivo(1, "D").orElseThrow());
            verify(auth).authenticate(any(), any(), any());
        }

        @Test
        @DisplayName("Auth: estado de sesión de un login sin cliente; ejecutivo sin contraseña configurada (nula)")
        void authRamas() {
            LoginRepository logins = mock(LoginRepository.class);
            CryptoService crypto = mock(CryptoService.class);
            AuthServiceImpl servicio = new AuthServiceImpl(logins, mock(com.proyecto.servicios.repositorys.cliente.UsuarioRepository.class),
                    crypto, mock(com.proyecto.servicios.security.JwtService.class), Clock.systemUTC(),
                    mock(com.proyecto.servicios.service.CodigoVerificacionService.class));
            ReflectionTestUtils.setField(servicio, "defaultTimeoutSeconds", 300);
            ReflectionTestUtils.setField(servicio, "ejecutivoUsuario", "ejecutivo");
            ReflectionTestUtils.setField(servicio, "ejecutivoPassword", null);
            LoginEntity login = new LoginEntity();
            login.setSesionActiva(true);
            login.setUltimaActividad(OffsetDateTime.now());
            when(crypto.hashBusqueda(anyString())).thenAnswer(i -> "h:" + i.getArgument(0));
            when(logins.findByUsernameHash("h:ana")).thenReturn(Optional.of(login));

            LoginResponse r = servicio.verificarEstadoSesion("ana", null);

            assertNull(r.getUsuarioId());
            assertTrue(r.getSesionActiva());
        }
    }

    @Nested
    @DisplayName("Handlers de la transacción")
    class Handlers {

        private final RegistroTransaccion registro = mock(RegistroTransaccion.class);

        private ContextoTransaccion contexto(TransaccionRequest request) {
            ContextoTransaccion ctx = new ContextoTransaccion(request, new UsuarioAutenticado(7L, "ana", RolEnum.CLIENTE));
            ctx.setTransaccionId(3L);
            ctx.setProducto(ProductoCatalogoEntity.builder().idProducto(205L).idServicio(108).tipoFront(2).build());
            return ctx;
        }

        @Test
        @DisplayName("confirmTx con un código distinto de 70 (ej. 02) no se toma como rechazo: sigue pendiente")
        void confirmacionConOtroCodigo() {
            ResultadoTransaccionHandler handler = new ResultadoTransaccionHandler(registro);
            when(registro.registrarPendiente(anyLong(), any(), any())).thenReturn(TransaccionResponse.builder().upc("TX1").build());
            ContextoTransaccion ctx = contexto(TransaccionRequest.builder().build());
            ctx.setResultado(GestoPagoTxResultado.builder().codigo("02").build());

            assertThrows(TransaccionPendienteException.class, () -> handler.manejarConfirmacion(ctx));
            verify(registro, never()).registrarRechazada(anyLong(), any(), any());
        }

        @Test
        @DisplayName("Un rechazo sin TEXTO del proveedor se informa como 'sin descripción'")
        void rechazoSinTexto() {
            ResultadoTransaccionHandler handler = new ResultadoTransaccionHandler(registro);
            when(registro.registrarRechazada(anyLong(), any(), any())).thenReturn(TransaccionResponse.builder().upc("TX1").build());
            ContextoTransaccion ctx = contexto(TransaccionRequest.builder().build());
            ctx.setResultado(GestoPagoTxResultado.builder().codigo("02").build());

            TransaccionRechazadaException ex = assertThrows(TransaccionRechazadaException.class, () -> handler.manejar(ctx));
            assertTrue(ex.getMessage().contains("sin descripción"), ex.getMessage());
        }

        @Test
        @DisplayName("Folio en blanco o de la misma referencia pero de otro servicio no permiten pagar")
        void folioDeReferencia() {
            VerificacionReferenciaRepository repo = mock(VerificacionReferenciaRepository.class);
            ReferenciaVerificadaHandler handler = new ReferenciaVerificadaHandler(repo, Clock.systemUTC());
            ContextoTransaccion enBlanco = contexto(TransaccionRequest.builder().referencia("123").folioVerificacion("  ").build());
            assertThrows(ReferenciaNoVerificadaException.class, () -> handler.manejar(enBlanco));

            when(repo.findByFolioAndUsuarioId("F", 7L)).thenReturn(Optional.of(VerificacionReferenciaEntity.builder()
                    .folio("F").usuarioId(7L).valida(true).idServicio(108).referencia("999")
                    .expiraEn(OffsetDateTime.now().plusMinutes(5)).build()));
            ContextoTransaccion otraReferencia = contexto(TransaccionRequest.builder().referencia("123").folioVerificacion("F").build());
            assertThrows(ReferenciaNoVerificadaException.class, () -> handler.manejar(otraReferencia));
        }
    }

    @Nested
    @DisplayName("Specifications con todos los filtros nulos")
    class SpecificationsNulas {

        @Test
        @DisplayName("Ningún filtro nulo agrega condiciones")
        @SuppressWarnings("unchecked")
        void filtrosNulos() {
            jakarta.persistence.criteria.CriteriaBuilder cb = mock(jakarta.persistence.criteria.CriteriaBuilder.class);
            jakarta.persistence.criteria.Root<UsuarioEntity> raiz = mock(jakarta.persistence.criteria.Root.class);
            jakarta.persistence.criteria.Root<com.proyecto.servicios.entity.cliente.CuentaEntity> raizCuenta =
                    mock(jakarta.persistence.criteria.Root.class);

            com.proyecto.servicios.repositorys.cliente.UsuarioSpecifications
                    .conFiltros(new ClienteBusquedaRequest(), java.time.ZoneId.of("UTC")).toPredicate(raiz, null, cb);
            com.proyecto.servicios.repositorys.cliente.CuentaSpecifications
                    .conFiltros(new CuentaBusquedaRequest()).toPredicate(raizCuenta, null, cb);

            verify(cb, times(2)).and();
            verifyNoInteractions(raiz, raizCuenta);
        }
    }
}
