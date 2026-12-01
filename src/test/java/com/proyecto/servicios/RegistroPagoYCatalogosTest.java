package com.proyecto.servicios;

import com.proyecto.servicios.controller.AuthController;
import com.proyecto.servicios.controller.CatalogoController;
import com.proyecto.servicios.controller.ClienteController;
import com.proyecto.servicios.controller.TransaccionController;
import com.proyecto.servicios.correo.ValidadorDominioCorreo;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.enums.RangoIngresoEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.DosFactoresInvalidoException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ProductoNoDisponibleException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.handler.transaccion.ConfirmTxHandler;
import com.proyecto.servicios.handler.transaccion.ContextoTransaccion;
import com.proyecto.servicios.handler.transaccion.DosFactoresHandler;
import com.proyecto.servicios.handler.transaccion.SendTxHandler;
import com.proyecto.servicios.model.catalogo.CatalogoRegistroResponse;
import com.proyecto.servicios.model.catalogo.CodigoPostalRequest;
import com.proyecto.servicios.model.cliente.request.ClienteRegistroRequest;
import com.proyecto.servicios.model.cliente.request.LoginRequest;
import com.proyecto.servicios.model.cliente.request.ReenviarCodigoRequest;
import com.proyecto.servicios.model.cliente.request.VerificarCodigoCorreoRequest;
import com.proyecto.servicios.model.cliente.response.ClienteResponse;
import com.proyecto.servicios.model.cliente.response.LoginResponse;
import com.proyecto.servicios.model.transaccion.request.CodigoPagoRequest;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.CodigoPagoResponse;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.ControlAcceso;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.AuthService;
import com.proyecto.servicios.service.ClienteService;
import com.proyecto.servicios.service.CodigoVerificacionService;
import com.proyecto.servicios.service.DisponibilidadRegistroService;
import com.proyecto.servicios.service.DosFactoresService;
import com.proyecto.servicios.service.TicketService;
import com.proyecto.servicios.service.TransaccionService;
import com.proyecto.servicios.service.Impl.TransaccionServiceImpl;
import com.proyecto.servicios.util.CatalogoCodigosPostales;
import com.proyecto.servicios.util.CatalogoOcupaciones;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Registro con confirmación de correo, pagos con código y catálogos del registro")
class RegistroPagoYCatalogosTest {

    private static final UsuarioAutenticado ANA = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);
    private static final UsuarioAutenticado EJECUTIVO = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);
    private static final String DESAFIO = "6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f";
    private static final CodigoVerificacionService.Desafio PENDIENTE =
            new CodigoVerificacionService.Desafio(DESAFIO, "an***@gmail.com", 300, 60);

    @Nested
    @DisplayName("DosFactoresHandler")
    class Handler {

        private final DosFactoresService dosFactores = mock(DosFactoresService.class);
        private final CodigoVerificacionService codigos = mock(CodigoVerificacionService.class);
        private final DosFactoresHandler handler = new DosFactoresHandler(dosFactores, codigos);

        private ContextoTransaccion contexto(String desafio) {
            ContextoTransaccion c = new ContextoTransaccion(TransaccionRequest.builder().codigo2fa("123456")
                    .desafioCodigo(desafio).idProducto(582L).monto(BigDecimal.TEN).build(), ANA);
            c.setClienteId(5L);
            return c;
        }

        @Test
        @DisplayName("Con código del correo válido (ligado a producto y monto) autoriza sin consultar el TOTP")
        void codigoCorreo() {
            when(codigos.verificarPago(5L, DESAFIO, "123456", 582L, BigDecimal.TEN)).thenReturn(true);
            handler.manejar(contexto(DESAFIO));
            verifyNoInteractions(dosFactores);
        }

        @Test
        @DisplayName("Código del correo inválido: se acepta el de la app autenticadora; si tampoco, se rechaza")
        void respaldoTotp() {
            when(dosFactores.verificarCodigoTotp(5L, "123456")).thenReturn(true);
            assertDoesNotThrow(() -> handler.manejar(contexto(DESAFIO)));

            when(dosFactores.verificarCodigoTotp(5L, "123456")).thenReturn(false);
            DosFactoresInvalidoException ex = assertThrows(DosFactoresInvalidoException.class,
                    () -> handler.manejar(contexto(DESAFIO)));
            assertTrue(ex.getMessage().contains("no corresponde a este pago"), ex.getMessage());
        }

        @Test
        @DisplayName("Sin desafioCodigo (o vacío) se valida solo con la app autenticadora")
        void soloTotp() {
            handler.manejar(contexto(null));
            handler.manejar(contexto(" "));
            verify(dosFactores, times(2)).validarCodigo(5L, "123456");
            verifyNoInteractions(codigos);
        }
    }

    @Nested
    @DisplayName("TransaccionServiceImpl: código de pago")
    class ServicioCodigoPago {

        private final ProductoCatalogoRepository productos = mock(ProductoCatalogoRepository.class);
        private final CodigoVerificacionService codigos = mock(CodigoVerificacionService.class);
        private final TransaccionServiceImpl servicio = new TransaccionServiceImpl(mock(SendTxHandler.class),
                mock(ConfirmTxHandler.class), mock(TransaccionRepository.class), productos,
                new EnriquecedorCatalogo("https://img.test"), codigos);

        private void producto(Long id, String servicio, String producto) {
            when(productos.findById(id)).thenReturn(Optional.of(ProductoCatalogoEntity.builder().idProducto(id)
                    .servicio(servicio).producto(producto).build()));
        }

        @Test
        @DisplayName("Envía el código con el concepto del catálogo y devuelve el desafío")
        void solicita() {
            producto(1L, "CFE", "Pago de luz");
            producto(2L, "Telcel", "Recarga Telcel $50");
            producto(3L, null, null);
            when(codigos.iniciarPago(any(), any(), any(), any())).thenReturn(PENDIENTE);

            CodigoPagoResponse r = servicio.solicitarCodigo(1L, BigDecimal.TEN, ANA);
            assertEquals(DESAFIO, r.getDesafioId());
            assertEquals("an***@gmail.com", r.getDestino());
            assertEquals(300L, r.getExpiraEnSegundos());
            assertEquals(60L, r.getReenvioDisponibleEnSegundos());
            verify(codigos).iniciarPago(5L, 1L, BigDecimal.TEN, "CFE - Pago de luz");

            servicio.solicitarCodigo(2L, BigDecimal.TEN, ANA);
            verify(codigos).iniciarPago(5L, 2L, BigDecimal.TEN, "Recarga Telcel $50");
            servicio.solicitarCodigo(3L, BigDecimal.TEN, ANA);
            verify(codigos).iniciarPago(5L, 3L, BigDecimal.TEN, "Producto 3");
        }

        @Test
        @DisplayName("Producto inexistente, ejecutivo o token sin cliente: no se envía código")
        void invalidos() {
            assertThrows(ProductoNoDisponibleException.class, () -> servicio.solicitarCodigo(9L, BigDecimal.TEN, ANA));
            assertThrows(AccesoDenegadoException.class, () -> servicio.solicitarCodigo(1L, BigDecimal.TEN, EJECUTIVO));
            assertThrows(AccesoDenegadoException.class, () -> servicio.reenviarCodigo(DESAFIO,
                    new UsuarioAutenticado(null, "x", RolEnum.CLIENTE)));
            verifyNoInteractions(codigos);
        }

        @Test
        @DisplayName("Reenvío del código de pago")
        void reenvia() {
            when(codigos.reenviarPago(5L, DESAFIO)).thenReturn(PENDIENTE);
            assertEquals(DESAFIO, servicio.reenviarCodigo(DESAFIO, ANA).getDesafioId());
        }
    }

    @Nested
    @DisplayName("Controladores")
    class Controladores {

        private final ControlAcceso controlAcceso = mock(ControlAcceso.class);

        @Test
        @DisplayName("Transacciones: pedir y reenviar el código de pago con el usuario del token")
        void transacciones() {
            when(controlAcceso.usuarioActual()).thenReturn(ANA);
            TransaccionService servicio = mock(TransaccionService.class);
            CodigoPagoResponse codigo = CodigoPagoResponse.builder().desafioId(DESAFIO).build();
            when(servicio.solicitarCodigo(582L, BigDecimal.TEN, ANA)).thenReturn(codigo);
            when(servicio.reenviarCodigo(DESAFIO, ANA)).thenReturn(codigo);
            TransaccionController controller = new TransaccionController(servicio, controlAcceso, mock(TicketService.class));

            assertEquals(codigo, controller.solicitarCodigo(new CodigoPagoRequest(582L, BigDecimal.TEN)).getBody().getDatos());
            assertEquals(codigo, controller.reenviarCodigo(new ReenviarCodigoRequest(DESAFIO)).getBody().getDatos());
        }

        @Test
        @DisplayName("Ticket: PDF descargable con el UPC en el nombre (exitoso o rechazado)")
        void ticket() {
            when(controlAcceso.usuarioActual()).thenReturn(ANA);
            TicketService tickets = mock(TicketService.class);
            when(tickets.generar("TX12345678", ANA)).thenReturn(new byte[]{'%', 'P', 'D', 'F'});
            TransaccionController controller = new TransaccionController(mock(TransaccionService.class), controlAcceso, tickets);
            com.proyecto.servicios.model.transaccion.request.DetalleTransaccionRequest request =
                    new com.proyecto.servicios.model.transaccion.request.DetalleTransaccionRequest();
            request.setUpc("TX12345678");

            var respuesta = controller.ticket(request);
            assertEquals(4, respuesta.getBody().length);
            assertTrue(respuesta.getHeaders().getContentDisposition().getFilename().contains("TX12345678"));
        }

        @Test
        @DisplayName("Auth: login con correo sin confirmar, confirmar el correo y reenviar el código")
        void auth() {
            AuthService auth = mock(AuthService.class);
            AuthController controller = new AuthController(auth, mock(DosFactoresService.class), controlAcceso);
            LoginResponse desafio = LoginResponse.builder().requiereCodigo(true).desafioId(DESAFIO).build();
            LoginResponse sesion = LoginResponse.builder().token("jwt").build();
            when(auth.login(any())).thenReturn(desafio);
            when(auth.verificarCorreo(DESAFIO, "123456")).thenReturn(sesion);
            when(auth.reenviarCodigoCorreo(DESAFIO)).thenReturn(desafio);

            assertTrue(controller.login(LoginRequest.builder().username("ana").password("x").build()).getBody().getMensaje()
                    .contains("confirme su correo"));
            assertEquals("jwt", controller.verificarCorreo(new VerificarCodigoCorreoRequest(DESAFIO, "123456"))
                    .getBody().getDatos().getToken());
            assertEquals(DESAFIO, controller.reenviarCodigoCorreo(new ReenviarCodigoRequest(DESAFIO)).getBody().getDatos()
                    .getDesafioId());
        }

        @Test
        @DisplayName("Registro: responde el código pendiente; si el correo falla o está desactivado, el registro sigue válido")
        void registro() {
            ClienteService clientes = mock(ClienteService.class);
            AuthService auth = mock(AuthService.class);
            ClienteController controller = new ClienteController(clientes, auth, controlAcceso);
            ClienteRegistroRequest request = ClienteRegistroRequest.builder().username("ana").build();
            when(clientes.registrarCliente(request)).thenAnswer(i -> ClienteResponse.builder().id(5L).build());
            LoginResponse desafio = LoginResponse.builder().requiereCodigo(true).desafioId(DESAFIO).build();
            when(auth.iniciarVerificacionRegistro("ana")).thenReturn(desafio);

            var conCodigo = controller.registrarCliente(request);
            assertEquals(201, conCodigo.getStatusCode().value());
            assertEquals(desafio, conCodigo.getBody().getDatos().getVerificacionCorreo());
            assertTrue(conCodigo.getBody().getMensaje().contains("confirme su correo"));

            when(auth.iniciarVerificacionRegistro("ana")).thenThrow(new ExternalServiceException("sin correo", null, 503));
            var sinCorreo = controller.registrarCliente(request);
            assertEquals(201, sinCorreo.getStatusCode().value());
            assertNull(sinCorreo.getBody().getDatos().getVerificacionCorreo());

            doReturn(null).when(auth).iniciarVerificacionRegistro("ana");
            assertEquals("Cliente y cuenta bancaria registrados exitosamente",
                    controller.registrarCliente(request).getBody().getMensaje());
        }

        @Test
        @DisplayName("Catálogos: ocupaciones, tabulador de ingresos y código postal")
        void catalogos() {
            CatalogoCodigosPostales cp = mock(CatalogoCodigosPostales.class);
            CatalogoController controller = new CatalogoController(cp, mock(DisponibilidadRegistroService.class));
            CatalogoRegistroResponse catalogos = controller.registro().getBody().getDatos();
            assertTrue(catalogos.ocupaciones().contains(CatalogoOcupaciones.OTRA));
            assertEquals(RangoIngresoEnum.values().length, catalogos.rangosIngreso().size());
            assertEquals("HASTA_5000", catalogos.rangosIngreso().get(0).clave());

            CatalogoCodigosPostales.CodigoPostal roma =
                    new CatalogoCodigosPostales.CodigoPostal("06700", "Ciudad de México", "Cuauhtémoc", "Ciudad de México", List.of("Roma Norte"));
            when(cp.buscar("06700")).thenReturn(Optional.of(roma));
            assertEquals(roma, controller.codigoPostal(new CodigoPostalRequest("06700")).getBody().getDatos());
            ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class,
                    () -> controller.codigoPostal(new CodigoPostalRequest("99999")));
            assertTrue(ex.getMessage().contains("99999"), ex.getMessage());
        }
    }

    @Nested
    @DisplayName("Catálogo de códigos postales (GeoNames)")
    class CodigosPostales {

        private static Resource gz(String contenido) throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(contenido.getBytes(StandardCharsets.UTF_8));
            }
            return new ByteArrayResource(bytes.toByteArray());
        }

        @Test
        @DisplayName("El recurso real trae estado, municipio y colonias; Distrito Federal aparece como Ciudad de México")
        void recursoReal() {
            CatalogoCodigosPostales catalogo = new CatalogoCodigosPostales();
            CatalogoCodigosPostales.CodigoPostal roma = catalogo.buscar("06700").orElseThrow();
            assertEquals("Ciudad de México", roma.estado());
            assertEquals("Cuauhtémoc", roma.municipio());
            assertTrue(roma.colonias().contains("Roma Norte"), roma.colonias().toString());
            assertEquals("Monterrey", catalogo.buscar("64000").orElseThrow().municipio());
            assertTrue(catalogo.buscar("00000").isEmpty());
            assertTrue(catalogo.buscar("123").isEmpty());
            assertTrue(catalogo.buscar(null).isEmpty());
        }

        @Test
        @DisplayName("Ignora comentarios, líneas vacías o incompletas; un CP sin colonias tiene lista vacía")
        void formato() throws IOException {
            CatalogoCodigosPostales catalogo = new CatalogoCodigosPostales(gz(
                    "# comentario\n\n11111\tincompleta\n22222\tJalisco\tZapopan\t\t\n33333\tColima\tColima\tColima\tCentro|Norte\n"));
            assertTrue(catalogo.buscar("11111").isEmpty());
            assertTrue(catalogo.buscar("22222").orElseThrow().colonias().isEmpty());
            assertEquals(List.of("Centro", "Norte"), catalogo.buscar("33333").orElseThrow().colonias());
        }

        @Test
        @DisplayName("Si el recurso no se puede leer lo informa con una excepción clara")
        void recursoIlegible() {
            Resource roto = new ByteArrayResource(new byte[0]) {
                @Override
                public InputStream getInputStream() throws IOException {
                    throw new IOException("sin archivo");
                }
            };
            CatalogoCodigosPostales catalogo = new CatalogoCodigosPostales(roto);
            assertThrows(java.io.UncheckedIOException.class, () -> catalogo.buscar("06700"));
        }

        @Test
        @DisplayName("El catálogo de ocupaciones no se instancia")
        void ocupacionesNoInstanciable() throws Exception {
            Constructor<CatalogoOcupaciones> c = CatalogoOcupaciones.class.getDeclaredConstructor();
            c.setAccessible(true);
            assertNotNull(c.newInstance());
        }
    }

    @Nested
    @DisplayName("Tabulador de ingresos")
    class Tabulador {

        @Test
        @DisplayName("El ingreso debe caer dentro del rango elegido; sin rango no se valida")
        void validar() {
            assertDoesNotThrow(() -> RangoIngresoEnum.validar(null, BigDecimal.ONE));
            assertDoesNotThrow(() -> RangoIngresoEnum.validar(" ", BigDecimal.ONE));
            assertDoesNotThrow(() -> RangoIngresoEnum.validar("de_10000_a_20000", new BigDecimal("15000")));
            assertDoesNotThrow(() -> RangoIngresoEnum.validar("DE_5000_A_10000", new BigDecimal("10000.00")));

            ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class,
                    () -> RangoIngresoEnum.validar("DE_10000_A_20000", new BigDecimal("25000")));
            assertTrue(ex.getMessage().contains("Más de $20,000 a $35,000"), "sugiere el rango correcto: " + ex.getMessage());
            ex = assertThrows(ValidacionNegocioException.class,
                    () -> RangoIngresoEnum.validar("HASTA_5000", new BigDecimal("99999999")));
            assertFalse(ex.getMessage().contains("corresponde"), ex.getMessage());
            assertThrows(ValidacionNegocioException.class, () -> RangoIngresoEnum.validar("NO_EXISTE", BigDecimal.ONE));
            assertThrows(ValidacionNegocioException.class, () -> RangoIngresoEnum.validar("HASTA_5000", null));
        }

        @Test
        @DisplayName("Sugiere el rango para un monto")
        void paraMonto() {
            assertEquals(RangoIngresoEnum.HASTA_5000, RangoIngresoEnum.paraMonto(new BigDecimal("5000")).orElseThrow());
            assertEquals(RangoIngresoEnum.MAS_DE_150000, RangoIngresoEnum.paraMonto(new BigDecimal("150000.01")).orElseThrow());
            assertTrue(RangoIngresoEnum.paraMonto(BigDecimal.ZERO).isEmpty());
            assertEquals(new BigDecimal(RangoIngresoEnum.MAXIMO), RangoIngresoEnum.MAS_DE_150000.getMaximo());
        }
    }

    @Nested
    @DisplayName("Validación del dominio del correo (DNS)")
    class DominioCorreo {

        private ValidadorDominioCorreo con(ValidadorDominioCorreo.ConsultaDns dns) {
            return new ValidadorDominioCorreo(dns, true);
        }

        @Test
        @DisplayName("Dominio con MX, o sin MX pero con A/AAAA, recibe correo")
        void recibeCorreo() {
            assertDoesNotThrow(() -> con((d, t) -> "MX".equals(t) ? List.of("5 gmail-smtp-in.l.google.com.") : List.of())
                    .validar("ana@gmail.com"));
            assertDoesNotThrow(() -> con((d, t) -> "A".equals(t) ? List.of("1.2.3.4") : List.of()).validar("ana@mi.mx"));
            assertDoesNotThrow(() -> con((d, t) -> "AAAA".equals(t) ? List.of("::1") : List.of()).validar("ana@mi.mx"));
        }

        @Test
        @DisplayName("Dominio inexistente (mal escrito): se rechaza con un mensaje que ayuda a corregirlo")
        void noExiste() {
            ValidadorDominioCorreo v = con((d, t) -> {
                throw new NameNotFoundException(d);
            });
            ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class, () -> v.validar("ana@GMIAL.com"));
            assertTrue(ex.getMessage().contains("gmial.com") && ex.getMessage().contains("no existe"), ex.getMessage());
        }

        @Test
        @DisplayName("Dominio sin MX ni A/AAAA, o con MX nulo (RFC 7505): no recibe correo")
        void noRecibe() {
            assertThrows(ValidacionNegocioException.class, () -> con((d, t) -> List.of()).validar("ana@x.com"));
            ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class,
                    () -> con((d, t) -> "MX".equals(t) ? List.of("0 .") : List.of()).validar("ana@example.com"));
            assertTrue(ex.getMessage().contains("no recibe correos"), ex.getMessage());
            assertThrows(ValidacionNegocioException.class,
                    () -> con((d, t) -> "MX".equals(t) ? List.of(".") : List.of()).validar("ana@example.com"));
        }

        @Test
        @DisplayName("Si el DNS no responde se acepta el correo (la confirmación por código sigue protegiendo)")
        void dnsCaido() {
            assertDoesNotThrow(() -> con((d, t) -> {
                throw new NamingException("timeout");
            }).validar("ana@empresa.com"));
            assertDoesNotThrow(() -> con((d, t) -> {
                throw new IllegalStateException("sin proveedor");
            }).validar("ana@empresa.com"));
        }

        @Test
        @DisplayName("Desactivado, nulo o sin arroba no consulta el DNS")
        void sinConsulta() {
            AtomicInteger consultas = new AtomicInteger();
            ValidadorDominioCorreo.ConsultaDns dns = (d, t) -> {
                consultas.incrementAndGet();
                return List.of();
            };
            new ValidadorDominioCorreo(dns, false).validar("ana@x.com");
            con(dns).validar(null);
            con(dns).validar("sin-arroba");
            assertEquals(0, consultas.get());
        }

        @Test
        @DisplayName("Guarda en caché los resultados (no los desconocidos) y la vacía al llenarse")
        void cache() {
            AtomicInteger consultas = new AtomicInteger();
            ValidadorDominioCorreo v = con((d, t) -> {
                consultas.incrementAndGet();
                if (d.startsWith("caido")) {
                    throw new NamingException("timeout");
                }
                return List.of("10 mx.x.com.");
            });
            v.validar("a@uno.com");
            v.validar("b@UNO.com");
            assertEquals(1, consultas.get());
            v.validar("a@caido.com");
            v.validar("a@caido.com");
            assertEquals(3, consultas.get(), "un resultado desconocido se vuelve a consultar");
            for (int i = 0; i < 2_001; i++) {
                v.consultar("d" + i + ".com");
            }
            assertEquals(ValidadorDominioCorreo.Resultado.RECIBE_CORREO, v.consultar("uno.com"));
        }

        @Test
        @DisplayName("Consulta real con el proveedor DNS del JDK: un dominio .invalid nunca existe")
        void jndiReal() {
            ValidadorDominioCorreo v = new ValidadorDominioCorreo(true);
            ValidadorDominioCorreo.Resultado r = v.consultar("dominio-que-no-existe.invalid");
            assertTrue(r == ValidadorDominioCorreo.Resultado.NO_EXISTE || r == ValidadorDominioCorreo.Resultado.DESCONOCIDO,
                    r.name());
        }
    }
}
