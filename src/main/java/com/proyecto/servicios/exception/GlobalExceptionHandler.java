package com.proyecto.servicios.exception;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import com.proyecto.servicios.model.common.RespuestaApi;
import com.proyecto.servicios.util.OcultadorDatosSensibles;
import feign.FeignException;
import feign.RetryableException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.LocalDate;
import java.time.temporal.Temporal;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Manejador global centralizado de excepciones.
 *
 * <p>Convierte cada tipo de error en una respuesta {@link RespuestaApi} con el código HTTP adecuado, un
 * mensaje específico y, para errores de validación, el mapa {@code errores} con el motivo de cada campo.
 * Los controladores no contienen bloques try-catch ni validaciones manuales: lanzan excepciones o delegan
 * en {@code @Valid}, y este componente las traduce. Nunca se devuelven trazas, SQL ni mensajes internos.</p>
 *
 * @author Equipo de Desarrollo
 * @version 3.0
 */
@Slf4j
@RestControllerAdvice
// Depende de muchas excepciones porque su función es centralizar el manejo de errores de toda la API. Dividirla en
// varios @RestControllerAdvice obligaría a controlar su orden: el manejador de Exception podría atrapar los demás.
@SuppressWarnings("java:S6539")
public class GlobalExceptionHandler {

    private static final String DETALLE_VALIDACION =
            "La petición tiene %d campo(s) con errores de validación; revise 'errores'";
    private static final String CUERPO_OBLIGATORIO =
            "El cuerpo de la petición es obligatorio y debe ser un objeto JSON válido";

    // ─────────────────────────────
    // 400 - DATOS DE ENTRADA
    // ─────────────────────────────

    /**
     * Errores de Bean Validation en los Request DTO anotados con {@code @Valid} (equivalente al ValidadorCampos de
     * referencia): devuelve cada campo inválido con su mensaje.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<RespuestaApi<Void>> handleValidationException(MethodArgumentNotValidException ex) {
        Map<String, String> errores = new TreeMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errores.merge(fieldError.getField(), mensaje(fieldError), (a, b) -> a + "; " + b);
        }
        for (ObjectError globalError : ex.getBindingResult().getGlobalErrors()) {
            errores.merge(globalError.getObjectName(), mensaje(globalError), (a, b) -> a + "; " + b);
        }
        log.warn("Datos de entrada inválidos: {}", errores);
        return construir(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO,
                String.format(DETALLE_VALIDACION, errores.size()),
                errores, HttpStatus.BAD_REQUEST);
    }

    /**
     * Restricciones incumplidas fuera de un Request DTO (validación de métodos).
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<RespuestaApi<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        Map<String, String> errores = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(v -> ultimoNodo(v.getPropertyPath()), v -> v.getMessage(),
                        (a, b) -> a + "; " + b, TreeMap::new));
        log.warn("Restricciones de validación incumplidas: {}", errores);
        return construir(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO,
                String.format(DETALLE_VALIDACION, errores.size()),
                errores, HttpStatus.BAD_REQUEST);
    }

    /**
     * Restricciones declaradas directamente sobre parámetros de métodos de controlador.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<RespuestaApi<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        Map<String, String> errores = new TreeMap<>();
        ex.getAllValidationResults().forEach(r -> r.getResolvableErrors().forEach(e ->
                errores.merge(r.getMethodParameter().getParameterName(), Objects.toString(e.getDefaultMessage(), ""),
                        (a, b) -> a + "; " + b)));
        log.warn("Parámetros inválidos: {}", errores);
        return construir(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO,
                String.format(DETALLE_VALIDACION, errores.size()),
                errores, HttpStatus.BAD_REQUEST);
    }

    /**
     * Cuerpo ausente, JSON mal formado o valores con un tipo de dato incompatible (ej. texto en un campo numérico,
     * fecha con formato incorrecto). Solo se informa el campo y el formato esperado, no el mensaje del parser.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<RespuestaApi<Void>> handleHttpMessageNotReadable(HttpMessageNotReadableException ex) {
        // Se usa la excepción de Jackson (no la causa más profunda, que puede ser p. ej. DateTimeParseException)
        // porque es la que conoce el campo y el tipo esperado.
        Throwable causa = excepcionJson(ex);
        String detalle;
        Map<String, String> errores = null;

        switch (causa) {
            case MismatchedInputException mie when mie.getPath().isEmpty() -> detalle = CUERPO_OBLIGATORIO;
            case MismatchedInputException mie -> {
                String campo = rutaJson(mie);
                String motivo = String.format("Debe ser %s", descripcionTipo(mie.getTargetType()));
                errores = Map.of(campo, motivo);
                detalle = String.format("El campo '%s' tiene un tipo de dato o formato inválido", campo);
            }
            case JsonProcessingException jpe when jpe.getLocation() != null ->
                    detalle = String.format("El cuerpo de la petición no es un JSON válido (línea %d, columna %d). "
                            + "Revise comillas, comas y llaves", jpe.getLocation().getLineNr(), jpe.getLocation().getColumnNr());
            default -> detalle = CUERPO_OBLIGATORIO;
        }
        log.warn("Cuerpo de petición ilegible: {}", detalle);
        return construir(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO, detalle, errores, HttpStatus.BAD_REQUEST);
    }

    // ─────────────────────────────
    // 401 / 403 - AUTENTICACIÓN Y AUTORIZACIÓN
    // ─────────────────────────────

    /**
     * Credenciales incorrectas, cliente dado de baja o sesión expirada.
     */
    @ExceptionHandler({CredencialesInvalidasException.class, SesionExpiradaException.class})
    public ResponseEntity<RespuestaApi<Void>> handleAuthSessionException(RuntimeException ex) {
        log.warn("Fallo de acceso o sesión: {}", ex.getMessage());
        CodigoRespuestaEnum codigo = ex instanceof SesionExpiradaException
                ? CodigoRespuestaEnum.ERROR_SESION_EXPIRADA
                : CodigoRespuestaEnum.ERROR_CREDENCIALES_INVALIDAS;
        return construir(codigo, ex.getMessage(), null, HttpStatus.UNAUTHORIZED);
    }

    /**
     * Operación protegida invocada sin un token válido.
     */
    @ExceptionHandler(NoAutenticadoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleNoAutenticado(NoAutenticadoException ex) {
        return construir(CodigoRespuestaEnum.ERROR_NO_AUTENTICADO, ex.getMessage(), null, HttpStatus.UNAUTHORIZED);
    }

    /**
     * Intento de operar sobre registros de otro cliente u operación no permitida para el rol.
     */
    @ExceptionHandler({AccesoDenegadoException.class, AccessDeniedException.class})
    public ResponseEntity<RespuestaApi<Void>> handleAccesoDenegado(RuntimeException ex) {
        String detalle = ex instanceof AccesoDenegadoException
                ? ex.getMessage()
                : "No tiene permisos para ejecutar esta operación";
        return construir(CodigoRespuestaEnum.ERROR_ACCESO_DENEGADO, detalle, null, HttpStatus.FORBIDDEN);
    }

    // ─────────────────────────────
    // 404 / 409 / 422 - NEGOCIO
    // ─────────────────────────────

    /**
     * Cliente o cuenta inexistente.
     */
    @ExceptionHandler({ClienteNoEncontradoException.class, CuentaNoEncontradaException.class})
    public ResponseEntity<RespuestaApi<Void>> handleNotFoundException(RuntimeException ex) {
        log.warn("Recurso no encontrado: {}", ex.getMessage());
        CodigoRespuestaEnum codigo = ex instanceof ClienteNoEncontradoException
                ? CodigoRespuestaEnum.ERROR_CLIENTE_NO_ENCONTRADO
                : CodigoRespuestaEnum.ERROR_CUENTA_NO_ENCONTRADA;
        return construir(codigo, ex.getMessage(), null, HttpStatus.NOT_FOUND);
    }

    /**
     * Duplicidad de CURP, RFC, correo o nombre de usuario.
     */
    @ExceptionHandler({
            CurpDuplicadaException.class,
            RfcDuplicadoException.class,
            CorreoDuplicadoException.class,
            UsuarioDuplicadoException.class
    })
    public ResponseEntity<RespuestaApi<Void>> handleDuplicityException(RuntimeException ex) {
        log.warn("Conflicto de unicidad detectado: {}", ex.getMessage());
        CodigoRespuestaEnum codigo;
        if (ex instanceof CurpDuplicadaException) {
            codigo = CodigoRespuestaEnum.ERROR_CURP_DUPLICADA;
        } else if (ex instanceof RfcDuplicadoException) {
            codigo = CodigoRespuestaEnum.ERROR_RFC_DUPLICADO;
        } else if (ex instanceof CorreoDuplicadoException) {
            codigo = CodigoRespuestaEnum.ERROR_CORREO_DUPLICADO;
        } else {
            codigo = CodigoRespuestaEnum.ERROR_USUARIO_DUPLICADO;
        }
        return construir(codigo, ex.getMessage(), null, HttpStatus.CONFLICT);
    }

    /**
     * Violación de restricciones de base de datos (ej. dos altas simultáneas con la misma CURP),
     * sin exponer el detalle SQL.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<RespuestaApi<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Violación de integridad de datos: {}", ex.getMostSpecificCause().getMessage());
        return construir(CodigoRespuestaEnum.ERROR_CONFLICTO_DATOS,
                "El registro entra en conflicto con información existente (dato único duplicado o referencia inválida)",
                null, HttpStatus.CONFLICT);
    }

    /**
     * Reglas de negocio incumplidas (ej. menor de edad, ingreso no positivo).
     */
    @ExceptionHandler(ValidacionNegocioException.class)
    public ResponseEntity<RespuestaApi<Void>> handleBusinessValidationException(ValidacionNegocioException ex) {
        log.warn("Violación de regla de negocio: {}", ex.getMessage());
        return construir(CodigoRespuestaEnum.ERROR_VALIDACION_NEGOCIO, ex.getMessage(), null, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    // ─────────────────────────────
    // TRANSACCIONES GESTOPAGO (un handler por nodo del flujo)
    // ─────────────────────────────

    /**
     * Nodo «Cliente Activo»: cliente dado de baja o cuenta no ACTIVA.
     */
    @ExceptionHandler(ClienteInactivoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleClienteInactivo(ClienteInactivoException ex) {
        log.warn("Transacción rechazada por estatus del cliente/cuenta: {}", ex.getMessage());
        return construir(CodigoRespuestaEnum.ERROR_CLIENTE_INACTIVO, ex.getMessage(), null, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /**
     * Nodo «Saldo»: fondos insuficientes.
     */
    @ExceptionHandler(SaldoInsuficienteException.class)
    public ResponseEntity<RespuestaApi<Void>> handleSaldoInsuficiente(SaldoInsuficienteException ex) {
        log.warn("Transacción rechazada por saldo: {}", ex.getMessage());
        return construir(CodigoRespuestaEnum.ERROR_SALDO_INSUFICIENTE, ex.getMessage(), null, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /**
     * Nodo «2FA»: código incorrecto, expirado o reutilizado.
     */
    @ExceptionHandler(DosFactoresInvalidoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleDosFactoresInvalido(DosFactoresInvalidoException ex) {
        return construir(CodigoRespuestaEnum.ERROR_2FA_INVALIDO, ex.getMessage(),
                Map.of("codigo2fa", "Código incorrecto, expirado o ya utilizado"), HttpStatus.FORBIDDEN);
    }

    /**
     * Nodo «2FA»: el cliente aún no activa su segundo factor.
     */
    @ExceptionHandler(DosFactoresNoConfiguradoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleDosFactoresNoConfigurado(DosFactoresNoConfiguradoException ex) {
        return construir(CodigoRespuestaEnum.ERROR_2FA_NO_CONFIGURADO, ex.getMessage(), null, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /**
     * Nodo «Sen Tx»: producto inexistente en el catálogo, monto distinto al precio o longitudes fuera de rango.
     */
    @ExceptionHandler(ProductoNoDisponibleException.class)
    public ResponseEntity<RespuestaApi<Void>> handleProductoNoDisponible(ProductoNoDisponibleException ex) {
        log.warn("Transacción rechazada por producto: {}", ex.getMessage());
        return construir(CodigoRespuestaEnum.ERROR_PRODUCTO_NO_DISPONIBLE, ex.getMessage(), null, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /**
     * Nodo «Cifrar Petición»: falla criptográfica (configuración de llave/IV). No se envió nada a GestoPago.
     */
    @ExceptionHandler(CifradoGestoPagoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleCifrado(CifradoGestoPagoException ex) {
        log.error("Error de cifrado GestoPago: ", ex);
        return construir(CodigoRespuestaEnum.ERROR_CIFRADO,
                "No fue posible preparar la petición segura al procesador de pagos; la operación no se envió",
                null, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * Nodo «Obtener Token»: GestoPago no entregó o rechazó el token de autorización.
     */
    @ExceptionHandler(TokenGestoPagoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleTokenGestoPago(TokenGestoPagoException ex) {
        log.error("Token GestoPago no disponible: {}", OcultadorDatosSensibles.ocultar(ex.getMessage()));
        return construir(CodigoRespuestaEnum.ERROR_TOKEN_PROVEEDOR, ex.getMessage(), null, HttpStatus.BAD_GATEWAY);
    }

    /**
     * Falló el handshake TLS con GestoPago (certificado no confiable o protocolo no permitido). El detalle técnico solo
     * va al log; al cliente no se le exponen datos del certificado.
     */
    @ExceptionHandler(CanalSeguroGestoPagoException.class)
    public ResponseEntity<RespuestaApi<Void>> handleCanalSeguro(CanalSeguroGestoPagoException ex) {
        log.error("Canal TLS con GestoPago rechazado: {}", OcultadorDatosSensibles.describir(ex.getCause() != null ? ex.getCause() : ex));
        return construir(CodigoRespuestaEnum.ERROR_CANAL_SEGURO, ex.getMessage(), null, HttpStatus.BAD_GATEWAY);
    }

    /**
     * La referencia no tiene el formato esperado o GestoPago respondió que no es válida.
     */
    @ExceptionHandler(ReferenciaInvalidaException.class)
    public ResponseEntity<RespuestaApi<Void>> handleReferenciaInvalida(ReferenciaInvalidaException ex) {
        log.warn("Referencia rechazada (código {}): {}", ex.getCodigoProveedor(), ex.getMessage());
        Map<String, String> errores = ex.getCodigoProveedor() == null
                ? Map.of("referencia", ex.getMessage())
                : Map.of("referencia", ex.getMessage(), "codigoProveedor", ex.getCodigoProveedor());
        return construir(CodigoRespuestaEnum.ERROR_REFERENCIA_INVALIDA, ex.getMessage(), errores, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /**
     * Pago de servicio sin una verificación de referencia válida, vigente y que coincida.
     */
    @ExceptionHandler(ReferenciaNoVerificadaException.class)
    public ResponseEntity<RespuestaApi<Void>> handleReferenciaNoVerificada(ReferenciaNoVerificadaException ex) {
        log.warn("Pago sin referencia validada: {}", ex.getMessage());
        return construir(CodigoRespuestaEnum.ERROR_REFERENCIA_NO_VERIFICADA, ex.getMessage(),
                Map.of("folioVerificacion", ex.getMessage()), HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /**
     * Nodo «Sen Tx Cifrado + Token»: GestoPago respondió un código de error (el monto ya fue liberado).
     */
    @ExceptionHandler(TransaccionRechazadaException.class)
    public ResponseEntity<RespuestaApi<Void>> handleTransaccionRechazada(TransaccionRechazadaException ex) {
        log.warn("Transacción {} rechazada por GestoPago (código {})", ex.getUpc(), ex.getCodigoProveedor());
        return construir(CodigoRespuestaEnum.ERROR_TRANSACCION_RECHAZADA, ex.getMessage(),
                datosRechazo(ex), HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /** UPC, código y número de autorización del rechazo (GestoPago responde -1 cuando no autoriza). */
    private static Map<String, String> datosRechazo(TransaccionRechazadaException ex) {
        Map<String, String> datos = new java.util.LinkedHashMap<>();
        datos.put("upc", ex.getUpc());
        datos.put("codigoProveedor", ex.getCodigoProveedor());
        datos.put("numeroAutorizacion", ex.getNumeroAutorizacion() != null ? ex.getNumeroAutorizacion() : "-1");
        return datos;
    }

    /**
     * Nodo «Sen Tx Cifrado + Token»: sin resultado confirmado (timeout); se debe consultar confirmTx.
     */
    @ExceptionHandler(TransaccionPendienteException.class)
    public ResponseEntity<RespuestaApi<Void>> handleTransaccionPendiente(TransaccionPendienteException ex) {
        log.warn("Transacción {} pendiente de confirmación", ex.getUpc());
        return construir(CodigoRespuestaEnum.ERROR_TRANSACCION_PENDIENTE, ex.getMessage(),
                Map.of("upc", ex.getUpc()), HttpStatus.GATEWAY_TIMEOUT);
    }

    /**
     * UPC inexistente (o de otro cliente) al confirmar.
     */
    @ExceptionHandler(TransaccionNoEncontradaException.class)
    public ResponseEntity<RespuestaApi<Void>> handleTransaccionNoEncontrada(TransaccionNoEncontradaException ex) {
        return construir(CodigoRespuestaEnum.ERROR_TRANSACCION_NO_ENCONTRADA, ex.getMessage(), null, HttpStatus.NOT_FOUND);
    }

    // ─────────────────────────────
    // HTTP - RUTA, MÉTODO Y CONTENIDO
    // ─────────────────────────────

    /**
     * Rutas inexistentes (ej. {@code GET /}).
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<RespuestaApi<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        HttpMethod metodo = ex.getHttpMethod();
        String detalle = String.format("No existe el recurso %s /%s. Consulte la documentación en /swagger-ui.html",
                metodo != null ? metodo.name() : "", ex.getResourcePath());
        return construir(CodigoRespuestaEnum.ERROR_RECURSO_NO_ENCONTRADO, detalle, null, HttpStatus.NOT_FOUND);
    }

    /**
     * Método HTTP no soportado por el recurso.
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<RespuestaApi<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        String detalle = String.format("El método %s no está permitido para este recurso. Métodos permitidos: %s",
                ex.getMethod(), ex.getSupportedHttpMethods());
        return construir(CodigoRespuestaEnum.ERROR_METODO_NO_PERMITIDO, detalle, null, HttpStatus.METHOD_NOT_ALLOWED);
    }

    /**
     * {@code Content-Type} distinto de JSON.
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<RespuestaApi<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        String detalle = ex.getContentType() == null
                ? String.format("La petición no indica el tipo de contenido. Envíe el cuerpo en JSON con 'Content-Type: %s'",
                        MediaType.APPLICATION_JSON_VALUE)
                : String.format("El tipo de contenido '%s' no es soportado. Use 'Content-Type: %s'",
                        ex.getContentType(), MediaType.APPLICATION_JSON_VALUE);
        return construir(CodigoRespuestaEnum.ERROR_TIPO_CONTENIDO, detalle, null, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    // ─────────────────────────────
    // SERVICIOS EXTERNOS
    // ─────────────────────────────

    /**
     * Autenticación rechazada por el servicio externo.
     */
    @ExceptionHandler(ExternalServiceAuthException.class)
    public ResponseEntity<RespuestaApi<Void>> handleExternalServiceAuthException(ExternalServiceAuthException ex) {
        log.error("Fallo de autenticación con el servicio externo: {}", OcultadorDatosSensibles.ocultar(ex.getMessage()));
        return construir(CodigoRespuestaEnum.ERROR_AUTENTICACION, ex.getMessage(), null, HttpStatus.UNAUTHORIZED);
    }

    /**
     * El servicio externo no respondió a tiempo.
     */
    @ExceptionHandler({ExternalServiceTimeoutException.class, RetryableException.class})
    public ResponseEntity<RespuestaApi<Void>> handleTimeoutException(Exception ex) {
        log.error("Timeout de comunicación con servicio externo: {}", OcultadorDatosSensibles.ocultar(ex.getMessage()));
        return construir(CodigoRespuestaEnum.ERROR_TIMEOUT,
                "El servicio externo no respondió dentro del tiempo límite configurado", null, HttpStatus.GATEWAY_TIMEOUT);
    }

    /**
     * Error devuelto por el servicio externo.
     */
    @ExceptionHandler(ExternalServiceException.class)
    public ResponseEntity<RespuestaApi<Void>> handleExternalServiceException(ExternalServiceException ex) {
        log.error("Error devuelto por el servicio externo (status {}): {}", ex.getStatusCode(), OcultadorDatosSensibles.ocultar(ex.getMessage()));
        return construir(CodigoRespuestaEnum.ERROR_SERVICIO_EXTERNO, ex.getMessage(), null, HttpStatus.BAD_GATEWAY);
    }

    /**
     * Respuesta no satisfactoria de un cliente Feign.
     */
    @ExceptionHandler(FeignException.class)
    public ResponseEntity<RespuestaApi<Void>> handleFeignException(FeignException ex) {
        log.error("Error de cliente Feign [status {}]: {}", ex.status(), OcultadorDatosSensibles.ocultar(ex.getMessage()));
        return construir(CodigoRespuestaEnum.ERROR_SERVICIO_EXTERNO, "Respuesta no satisfactoria del servicio remoto",
                null, HttpStatus.BAD_GATEWAY);
    }

    // ─────────────────────────────
    // 500 - NO CONTROLADO
    // ─────────────────────────────

    /**
     * Cualquier excepción no prevista: se registra completa en el log y al cliente solo se le informa que ocurrió
     * un error interno, sin trazas ni detalles técnicos.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<RespuestaApi<Void>> handleGenericException(Exception ex) {
        log.error("Error interno no controlado en el servidor: ", ex);
        return construir(CodigoRespuestaEnum.ERROR_INTERNO,
                "Ocurrió un error inesperado al procesar la solicitud; intente más tarde o contacte a soporte técnico",
                null, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    // ─────────────────────────────
    // AUXILIARES
    // ─────────────────────────────

    private ResponseEntity<RespuestaApi<Void>> construir(CodigoRespuestaEnum codigo, String detalle,
                                                         Map<String, String> errores, HttpStatus status) {
        return new ResponseEntity<>(RespuestaApi.error(codigo, detalle, errores), status);
    }

    private static String mensaje(ObjectError error) {
        return Objects.toString(error.getDefaultMessage(), "Valor inválido");
    }

    private static String ultimoNodo(Path path) {
        String nombre = null;
        for (Path.Node nodo : path) {
            nombre = nodo.getName();
        }
        return nombre != null ? nombre : path.toString();
    }

    private static Throwable excepcionJson(HttpMessageNotReadableException ex) {
        for (Throwable t = ex.getCause(); t != null && t != t.getCause(); t = t.getCause()) {
            if (t instanceof JsonProcessingException) {
                return t;
            }
        }
        return ex;
    }

    private static String rutaJson(MismatchedInputException ex) {
        StringBuilder ruta = new StringBuilder();
        for (JsonMappingException.Reference ref : ex.getPath()) {
            if (ref.getFieldName() != null) {
                if (!ruta.isEmpty()) {
                    ruta.append('.');
                }
                ruta.append(ref.getFieldName());
            } else if (ref.getIndex() >= 0) {
                ruta.append('[').append(ref.getIndex()).append(']');
            }
        }
        return ruta.toString();
    }

    private static String descripcionTipo(Class<?> tipo) {
        if (tipo == null) {
            return "un valor del tipo esperado";
        }
        if (LocalDate.class.isAssignableFrom(tipo)) {
            return "una fecha con formato YYYY-MM-DD";
        }
        if (Temporal.class.isAssignableFrom(tipo)) {
            return "una fecha/hora en formato ISO-8601";
        }
        if (Number.class.isAssignableFrom(tipo) || (tipo.isPrimitive() && tipo != boolean.class)) {
            return "un valor numérico directo (sin comillas)";
        }
        if (Boolean.class == tipo || boolean.class == tipo) {
            return "true o false (sin comillas)";
        }
        if (CharSequence.class.isAssignableFrom(tipo)) {
            return "un texto entre comillas";
        }
        if (tipo.isEnum()) {
            return "uno de los valores permitidos";
        }
        return "un objeto JSON con la estructura documentada";
    }
}
