package com.proyecto.servicios.exception;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.io.ContentReference;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import com.proyecto.servicios.model.common.RespuestaApi;
import feign.FeignException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("GlobalExceptionHandler - un caso por tipo de excepción")
class GlobalExceptionHandlerCasosTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    // ─────────────────────────────
    // 400 - DATOS DE ENTRADA
    // ─────────────────────────────

    @Test
    @DisplayName("Bean Validation en el cuerpo: junta los mensajes por campo y los errores globales")
    void validacionDelCuerpo() throws NoSuchMethodException {
        BeanPropertyBindingResult resultado = new BeanPropertyBindingResult(new Object(), "peticion");
        resultado.addError(new FieldError("peticion", "curp", "formato inválido"));
        resultado.addError(new FieldError("peticion", "curp", "longitud inválida"));
        resultado.addError(new FieldError("peticion", "rfc", null, false, null, null, null));
        resultado.addError(new ObjectError("peticion", "campos no permitidos"));
        MethodParameter parametro = new MethodParameter(Object.class.getMethod("toString"), -1);

        ResponseEntity<RespuestaApi<Void>> r = handler.handleValidationException(
                new MethodArgumentNotValidException(parametro, resultado));

        assertRespuesta(r, HttpStatus.BAD_REQUEST, CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO);
        Map<String, String> errores = r.getBody().getErrores();
        assertEquals("formato inválido; longitud inválida", errores.get("curp"));
        assertEquals("Valor inválido", errores.get("rfc"));
        assertEquals("campos no permitidos", errores.get("peticion"));
        assertTrue(r.getBody().getDetalle().contains("3 campo(s)"));
    }

    @Test
    @DisplayName("Restricciones de métodos: usa el último nodo de la ruta o la ruta completa si no tiene nombre")
    void restriccionesDeMetodo() {
        ConstraintViolation<?> primera = violacion("guardar.peticion.monto", "debe ser positivo");
        ConstraintViolation<?> segunda = violacion("guardar.peticion.monto", "máximo 2 decimales");
        ConstraintViolation<?> sinNombre = violacion(null, "inválido");

        ResponseEntity<RespuestaApi<Void>> r = handler.handleConstraintViolation(
                new ConstraintViolationException(Set.of(primera, segunda, sinNombre)));

        assertRespuesta(r, HttpStatus.BAD_REQUEST, CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO);
        Map<String, String> errores = r.getBody().getErrores();
        assertTrue(errores.get("monto").contains("debe ser positivo"));
        assertTrue(errores.get("monto").contains("máximo 2 decimales"));
        assertEquals("inválido", errores.get("ruta-sin-nombre"));
    }

    @Test
    @DisplayName("Restricciones sobre parámetros del controlador")
    void validacionDeParametros() {
        MessageSourceResolvable conMensaje = mock(MessageSourceResolvable.class);
        when(conMensaje.getDefaultMessage()).thenReturn("obligatorio");
        MessageSourceResolvable sinMensaje = mock(MessageSourceResolvable.class);
        MethodParameter parametro = mock(MethodParameter.class);
        when(parametro.getParameterName()).thenReturn("request");
        ParameterValidationResult resultado = mock(ParameterValidationResult.class);
        when(resultado.getMethodParameter()).thenReturn(parametro);
        when(resultado.getResolvableErrors()).thenReturn(List.of(conMensaje, sinMensaje));
        HandlerMethodValidationException ex = mock(HandlerMethodValidationException.class);
        when(ex.getAllValidationResults()).thenReturn(List.of(resultado));

        ResponseEntity<RespuestaApi<Void>> r = handler.handleHandlerMethodValidation(ex);

        assertRespuesta(r, HttpStatus.BAD_REQUEST, CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO);
        assertEquals("obligatorio; ", r.getBody().getErrores().get("request"));
    }

    @Test
    @DisplayName("Cuerpo vacío o sin JSON reconocible")
    void cuerpoVacio() {
        MismatchedInputException sinRuta = MismatchedInputException.from(null, String.class, "No content");
        HttpMessageNotReadableException sinCausaJson = new HttpMessageNotReadableException("ilegible",
                new IllegalStateException("otra causa"), entrada());
        HttpMessageNotReadableException sinUbicacion = noLegible(new JsonMappingException(null, "sin ubicación"));

        for (HttpMessageNotReadableException ex : List.of(noLegible(sinRuta), sinCausaJson, sinUbicacion)) {
            ResponseEntity<RespuestaApi<Void>> r = handler.handleHttpMessageNotReadable(ex);
            assertRespuesta(r, HttpStatus.BAD_REQUEST, CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO);
            assertEquals("El cuerpo de la petición es obligatorio y debe ser un objeto JSON válido", r.getBody().getDetalle());
            assertNull(r.getBody().getErrores());
        }
    }

    @Test
    @DisplayName("JSON mal formado: informa línea y columna")
    void jsonMalFormado() {
        JsonParseException ex = new JsonParseException(null, "coma faltante", new JsonLocation(ContentReference.unknown(), 10L, 3, 7));

        ResponseEntity<RespuestaApi<Void>> r = handler.handleHttpMessageNotReadable(noLegible(ex));

        assertTrue(r.getBody().getDetalle().contains("línea 3, columna 7"));
    }

    static Stream<Arguments> tiposEsperados() {
        return Stream.of(
                Arguments.of(LocalDate.class, "una fecha con formato YYYY-MM-DD"),
                Arguments.of(LocalDateTime.class, "una fecha/hora en formato ISO-8601"),
                Arguments.of(BigDecimal.class, "un valor numérico directo (sin comillas)"),
                Arguments.of(int.class, "un valor numérico directo (sin comillas)"),
                Arguments.of(Boolean.class, "true o false (sin comillas)"),
                Arguments.of(boolean.class, "true o false (sin comillas)"),
                Arguments.of(String.class, "un texto entre comillas"),
                Arguments.of(HttpStatus.class, "uno de los valores permitidos"),
                Arguments.of(Map.class, "un objeto JSON con la estructura documentada"),
                Arguments.of(null, "un valor del tipo esperado"));
    }

    @ParameterizedTest
    @MethodSource("tiposEsperados")
    @DisplayName("Tipo de dato incompatible: informa el campo (con su ruta) y el formato esperado")
    void tipoIncompatible(Class<?> tipo, String esperado) {
        MismatchedInputException ex = MismatchedInputException.from(null, tipo, "tipo incompatible");
        ex.prependPath(new Object(), "valor");
        ex.prependPath(new Object(), 2);
        ex.prependPath(new Object(), "datos");
        ex.prependPath(new JsonMappingException.Reference(null, -1));

        ResponseEntity<RespuestaApi<Void>> r = handler.handleHttpMessageNotReadable(noLegible(ex));

        assertEquals("Debe ser " + esperado, r.getBody().getErrores().get("datos[2].valor"));
        assertEquals("El campo 'datos[2].valor' tiene un tipo de dato o formato inválido", r.getBody().getDetalle());
    }

    // ─────────────────────────────
    // 401 / 403 / 404 / 409 / 422
    // ─────────────────────────────

    @Test
    @DisplayName("Autenticación, sesión y autorización")
    void autenticacionYAutorizacion() {
        assertRespuesta(handler.handleAuthSessionException(new CredencialesInvalidasException("x")),
                HttpStatus.UNAUTHORIZED, CodigoRespuestaEnum.ERROR_CREDENCIALES_INVALIDAS);
        assertRespuesta(handler.handleAuthSessionException(new SesionExpiradaException("x")),
                HttpStatus.UNAUTHORIZED, CodigoRespuestaEnum.ERROR_SESION_EXPIRADA);
        assertRespuesta(handler.handleNoAutenticado(new NoAutenticadoException("x")),
                HttpStatus.UNAUTHORIZED, CodigoRespuestaEnum.ERROR_NO_AUTENTICADO);

        ResponseEntity<RespuestaApi<Void>> propio = handler.handleAccesoDenegado(new AccesoDenegadoException("ajeno"));
        assertRespuesta(propio, HttpStatus.FORBIDDEN, CodigoRespuestaEnum.ERROR_ACCESO_DENEGADO);
        assertEquals("ajeno", propio.getBody().getDetalle());
        ResponseEntity<RespuestaApi<Void>> spring = handler.handleAccesoDenegado(new AccessDeniedException("interno"));
        assertEquals("No tiene permisos para ejecutar esta operación", spring.getBody().getDetalle());
    }

    @Test
    @DisplayName("Recursos inexistentes, duplicados, integridad y reglas de negocio")
    void negocio() {
        assertRespuesta(handler.handleNotFoundException(new ClienteNoEncontradoException("x")),
                HttpStatus.NOT_FOUND, CodigoRespuestaEnum.ERROR_CLIENTE_NO_ENCONTRADO);
        assertRespuesta(handler.handleNotFoundException(new CuentaNoEncontradaException("x")),
                HttpStatus.NOT_FOUND, CodigoRespuestaEnum.ERROR_CUENTA_NO_ENCONTRADA);
        assertRespuesta(handler.handleDuplicityException(new CurpDuplicadaException("x")),
                HttpStatus.CONFLICT, CodigoRespuestaEnum.ERROR_CURP_DUPLICADA);
        assertRespuesta(handler.handleDuplicityException(new RfcDuplicadoException("x")),
                HttpStatus.CONFLICT, CodigoRespuestaEnum.ERROR_RFC_DUPLICADO);
        assertRespuesta(handler.handleDuplicityException(new CorreoDuplicadoException("x")),
                HttpStatus.CONFLICT, CodigoRespuestaEnum.ERROR_CORREO_DUPLICADO);
        assertRespuesta(handler.handleDuplicityException(new UsuarioDuplicadoException("x")),
                HttpStatus.CONFLICT, CodigoRespuestaEnum.ERROR_USUARIO_DUPLICADO);

        ResponseEntity<RespuestaApi<Void>> integridad = handler.handleDataIntegrity(
                new DataIntegrityViolationException("x", new IllegalStateException("duplicate key curp")));
        assertRespuesta(integridad, HttpStatus.CONFLICT, CodigoRespuestaEnum.ERROR_CONFLICTO_DATOS);
        assertFalse(integridad.getBody().getDetalle().contains("duplicate key"));

        assertRespuesta(handler.handleBusinessValidationException(new ValidacionNegocioException("x")),
                HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_VALIDACION_NEGOCIO);
    }

    @Test
    @DisplayName("Nodos del flujo de transacción")
    void transacciones() {
        assertRespuesta(handler.handleClienteInactivo(new ClienteInactivoException("x")),
                HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_CLIENTE_INACTIVO);
        assertRespuesta(handler.handleSaldoInsuficiente(new SaldoInsuficienteException("x")),
                HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_SALDO_INSUFICIENTE);
        ResponseEntity<RespuestaApi<Void>> dosFactores = handler.handleDosFactoresInvalido(new DosFactoresInvalidoException("x"));
        assertRespuesta(dosFactores, HttpStatus.FORBIDDEN, CodigoRespuestaEnum.ERROR_2FA_INVALIDO);
        assertTrue(dosFactores.getBody().getErrores().containsKey("codigo2fa"));
        assertRespuesta(handler.handleDosFactoresNoConfigurado(new DosFactoresNoConfiguradoException("x")),
                HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_2FA_NO_CONFIGURADO);
        assertRespuesta(handler.handleProductoNoDisponible(new ProductoNoDisponibleException("x")),
                HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_PRODUCTO_NO_DISPONIBLE);
        assertRespuesta(handler.handleCifrado(new CifradoGestoPagoException("x", new IllegalStateException())),
                HttpStatus.INTERNAL_SERVER_ERROR, CodigoRespuestaEnum.ERROR_CIFRADO);
        assertRespuesta(handler.handleTokenGestoPago(new TokenGestoPagoException("password=123")),
                HttpStatus.BAD_GATEWAY, CodigoRespuestaEnum.ERROR_TOKEN_PROVEEDOR);
        assertRespuesta(handler.handleCanalSeguro(new CanalSeguroGestoPagoException("x", new IllegalStateException("tls"))),
                HttpStatus.BAD_GATEWAY, CodigoRespuestaEnum.ERROR_CANAL_SEGURO);
        assertRespuesta(handler.handleCanalSeguro(new CanalSeguroGestoPagoException("x", null)),
                HttpStatus.BAD_GATEWAY, CodigoRespuestaEnum.ERROR_CANAL_SEGURO);

        ResponseEntity<RespuestaApi<Void>> formato = handler.handleReferenciaInvalida(new ReferenciaInvalidaException("x", null));
        assertRespuesta(formato, HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_REFERENCIA_INVALIDA);
        assertEquals(Set.of("referencia"), formato.getBody().getErrores().keySet());
        ResponseEntity<RespuestaApi<Void>> proveedor = handler.handleReferenciaInvalida(new ReferenciaInvalidaException("x", "05"));
        assertEquals("05", proveedor.getBody().getErrores().get("codigoProveedor"));

        assertRespuesta(handler.handleReferenciaNoVerificada(new ReferenciaNoVerificadaException("x")),
                HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_REFERENCIA_NO_VERIFICADA);
        ResponseEntity<RespuestaApi<Void>> rechazada = handler.handleTransaccionRechazada(
                new TransaccionRechazadaException("UPC1", "02", "x"));
        assertRespuesta(rechazada, HttpStatus.UNPROCESSABLE_ENTITY, CodigoRespuestaEnum.ERROR_TRANSACCION_RECHAZADA);
        assertEquals("02", rechazada.getBody().getErrores().get("codigoProveedor"));
        assertRespuesta(handler.handleTransaccionPendiente(new TransaccionPendienteException("UPC1", "x")),
                HttpStatus.GATEWAY_TIMEOUT, CodigoRespuestaEnum.ERROR_TRANSACCION_PENDIENTE);
        assertRespuesta(handler.handleTransaccionNoEncontrada(new TransaccionNoEncontradaException("x")),
                HttpStatus.NOT_FOUND, CodigoRespuestaEnum.ERROR_TRANSACCION_NO_ENCONTRADA);
    }

    // ─────────────────────────────
    // HTTP Y SERVICIOS EXTERNOS
    // ─────────────────────────────

    @Test
    @DisplayName("Ruta inexistente, método y tipo de contenido no soportados")
    void http() {
        ResponseEntity<RespuestaApi<Void>> ruta = handler.handleNoResourceFound(
                new NoResourceFoundException(HttpMethod.GET, "inexistente"));
        assertRespuesta(ruta, HttpStatus.NOT_FOUND, CodigoRespuestaEnum.ERROR_RECURSO_NO_ENCONTRADO);
        assertTrue(ruta.getBody().getDetalle().contains("GET /inexistente"));
        NoResourceFoundException sinMetodo = mock(NoResourceFoundException.class);
        when(sinMetodo.getResourcePath()).thenReturn("x");
        assertTrue(handler.handleNoResourceFound(sinMetodo).getBody().getDetalle().contains("recurso  /x"));

        assertRespuesta(handler.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("PATCH", List.of("POST"))),
                HttpStatus.METHOD_NOT_ALLOWED, CodigoRespuestaEnum.ERROR_METODO_NO_PERMITIDO);

        ResponseEntity<RespuestaApi<Void>> sinTipo = handler.handleMediaTypeNotSupported(
                new HttpMediaTypeNotSupportedException("sin tipo"));
        assertRespuesta(sinTipo, HttpStatus.UNSUPPORTED_MEDIA_TYPE, CodigoRespuestaEnum.ERROR_TIPO_CONTENIDO);
        assertTrue(sinTipo.getBody().getDetalle().contains("no indica el tipo de contenido"));
        ResponseEntity<RespuestaApi<Void>> xml = handler.handleMediaTypeNotSupported(
                new HttpMediaTypeNotSupportedException(MediaType.APPLICATION_XML, List.of(MediaType.APPLICATION_JSON)));
        assertTrue(xml.getBody().getDetalle().contains("application/xml"));
    }

    @Test
    @DisplayName("Error de Feign sin traducir")
    void feign() {
        FeignException ex = mock(FeignException.class);
        when(ex.status()).thenReturn(500);
        when(ex.getMessage()).thenReturn("GET http://x?password=secreto");

        ResponseEntity<RespuestaApi<Void>> r = handler.handleFeignException(ex);

        assertRespuesta(r, HttpStatus.BAD_GATEWAY, CodigoRespuestaEnum.ERROR_SERVICIO_EXTERNO);
        assertEquals("Respuesta no satisfactoria del servicio remoto", r.getBody().getDetalle());
    }

    // ─────────────────────────────
    // AUXILIARES
    // ─────────────────────────────

    private static void assertRespuesta(ResponseEntity<RespuestaApi<Void>> r, HttpStatus status, CodigoRespuestaEnum codigo) {
        assertEquals(status, r.getStatusCode());
        assertEquals(codigo, r.getBody().getCodigoRespuesta());
        assertEquals(codigo.getCodigo(), r.getBody().getCodigo());
    }

    private static MockHttpInputMessage entrada() {
        return new MockHttpInputMessage(new byte[0]);
    }

    private static HttpMessageNotReadableException noLegible(Throwable causa) {
        return new HttpMessageNotReadableException("JSON ilegible", causa, entrada());
    }

    @SuppressWarnings("unchecked")
    private static ConstraintViolation<?> violacion(String ruta, String mensaje) {
        ConstraintViolation<Object> v = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        if (ruta == null) {
            Path.Node nodo = mock(Path.Node.class);
            when(path.iterator()).thenAnswer(i -> List.of(nodo).iterator());
            when(path.toString()).thenReturn("ruta-sin-nombre");
        } else {
            List<Path.Node> nodos = Stream.of(ruta.split("\\.")).map(nombre -> {
                Path.Node nodo = mock(Path.Node.class);
                when(nodo.getName()).thenReturn(nombre);
                return nodo;
            }).toList();
            when(path.iterator()).thenAnswer(i -> nodos.iterator());
        }
        when(v.getPropertyPath()).thenReturn(path);
        when(v.getMessage()).thenReturn(mensaje);
        return v;
    }
}
