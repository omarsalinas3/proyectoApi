package com.proyecto.servicios.controller;

import com.proyecto.servicios.model.common.PaginaResponse;
import com.proyecto.servicios.model.common.RespuestaApi;
import com.proyecto.servicios.model.transaccion.request.DetalleTransaccionRequest;
import com.proyecto.servicios.model.transaccion.request.HistorialTransaccionesRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.model.cliente.request.ReenviarCodigoRequest;
import com.proyecto.servicios.model.transaccion.request.CodigoPagoRequest;
import com.proyecto.servicios.model.transaccion.request.ConfirmarTransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.CodigoPagoResponse;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.security.ControlAcceso;
import com.proyecto.servicios.service.TicketService;
import com.proyecto.servicios.service.TransaccionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controlador REST de transacciones (pagos de servicios, recargas y PINes) procesadas por GestoPago.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/transacciones")
@RequiredArgsConstructor
@Tag(name = "Transacciones", description = "Pago de servicios, recargas y PINes con GestoPago (sendTx / confirmTx)")
@ApiResponse(responseCode = "400", description = "Datos de entrada inválidos (detalle por campo en 'errores')",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
@ApiResponse(responseCode = "401", description = "Falta el token Bearer o es inválido/expirado",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
@ApiResponse(responseCode = "403", description = "La cuenta no pertenece al cliente o el código 2FA no es válido",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
@ApiResponse(responseCode = "422", description = "Cliente/cuenta inactivos, saldo insuficiente, 2FA no activado, "
        + "producto no disponible o transacción rechazada por GestoPago",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
@ApiResponse(responseCode = "502", description = "No fue posible comunicarse o autenticarse con GestoPago",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
@ApiResponse(responseCode = "504", description = "GestoPago no confirmó el resultado; consulte /confirmar con el UPC",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
public class TransaccionController {

    private final TransaccionService transaccionService;
    private final ControlAcceso controlAcceso;
    private final TicketService ticketService;

    @Operation(
            summary = "Enviar transacción (sendTx)",
            description = "Valida cliente activo, saldo y código 2FA; arma el payload de GestoPago, lo cifra con AES-256, "
                    + "obtiene el token vigente, envía la transacción y, si es exitosa, carga el monto a la cuenta. "
                    + "El pago se autoriza con el código que llegó al correo (codigo2fa + desafioCodigo, ver POST "
                    + "/codigo) o, si el cliente la tiene activa, con el código de su app autenticadora (solo codigo2fa)."
    )
    @ApiResponse(responseCode = "201", description = "Pago exitoso: transacción aplicada y monto cargado")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<TransaccionResponse>> enviar(@Valid @RequestBody TransaccionRequest request) {
        log.info("Petición POST /api/v1/transacciones (producto {}, servicio {})", request.getIdProducto(), request.getIdServicio());
        TransaccionResponse transaccion = transaccionService.enviar(request, controlAcceso.usuarioActual());
        return new ResponseEntity<>(RespuestaApi.exito("¡Pago exitoso! " + transaccion.getMensajeProveedor(), transaccion),
                HttpStatus.CREATED);
    }

    @Operation(
            summary = "Pedir el código que autoriza un pago",
            description = "Envía al correo del cliente un código de 6 dígitos que solo sirve para el producto y monto "
                    + "indicados (vigencia de 5 minutos). Si ya hay uno vigente para el mismo pago, no envía otro."
    )
    @ApiResponse(responseCode = "200", description = "Código enviado; datos.desafioId va en desafioCodigo al pagar")
    @ApiResponse(responseCode = "503", description = "No se pudo enviar el correo",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
    @PostMapping(value = "/codigo", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<CodigoPagoResponse>> solicitarCodigo(@Valid @RequestBody CodigoPagoRequest request) {
        CodigoPagoResponse codigo = transaccionService.solicitarCodigo(request.getIdProducto(), request.getMonto(),
                controlAcceso.usuarioActual());
        return ResponseEntity.ok(RespuestaApi.exito("Le enviamos a su correo el código para autorizar el pago", codigo));
    }

    @Operation(
            summary = "Reenviar el código que autoriza un pago",
            description = "Envía un código nuevo para el mismo pago (invalida el anterior). Hay que esperar 60 s entre envíos."
    )
    @ApiResponse(responseCode = "200", description = "Código reenviado")
    @ApiResponse(responseCode = "422", description = "Aún no pasa la espera o se alcanzó el máximo de envíos",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
    @PostMapping(value = "/codigo/reenviar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<CodigoPagoResponse>> reenviarCodigo(@Valid @RequestBody ReenviarCodigoRequest request) {
        CodigoPagoResponse codigo = transaccionService.reenviarCodigo(request.getDesafioId(), controlAcceso.usuarioActual());
        return ResponseEntity.ok(RespuestaApi.exito("Le enviamos un código nuevo a su correo", codigo));
    }

    @Operation(
            summary = "Confirmar transacción pendiente (confirmTx)",
            description = "Consulta en GestoPago el resultado de una transacción que quedó pendiente por timeout. Solo se "
                    + "permite 62 segundos después del envío y dentro de las 24 horas siguientes."
    )
    @ApiResponse(responseCode = "200", description = "La transacción fue aplicada y el monto se cargó")
    @PostMapping(value = "/confirmar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<TransaccionResponse>> confirmar(@Valid @RequestBody ConfirmarTransaccionRequest request) {
        log.info("Petición POST /api/v1/transacciones/confirmar (upc {})", request.getUpc());
        TransaccionResponse transaccion = transaccionService.confirmar(request.getUpc(), controlAcceso.usuarioActual());
        return ResponseEntity.ok(RespuestaApi.exito("La transacción fue aplicada exitosamente", transaccion));
    }

    @Operation(
            summary = "Historial de pagos",
            description = "Pagos del cliente autenticado, del más reciente al más antiguo, con servicio, logotipo, fecha, "
                    + "referencia, importe, folio y estatus. Paginado (tamaño 1 a 50) y con filtro opcional por estatus."
    )
    @PostMapping(value = "/historial", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<PaginaResponse<TransaccionHistorialResponse>>> historial(
            @Valid @RequestBody HistorialTransaccionesRequest request) {
        log.info("Petición POST /api/v1/transacciones/historial (página {})", request.getPagina());
        PaginaResponse<TransaccionHistorialResponse> pagina = transaccionService.historial(request, controlAcceso.usuarioActual());
        return ResponseEntity.ok(RespuestaApi.exito("Historial de pagos", pagina));
    }

    @Operation(
            summary = "Detalle de un pago",
            description = "Detalle de una operación del cliente autenticado, por su UPC. Una operación de otro cliente responde 404."
    )
    @PostMapping(value = "/detalle", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<TransaccionHistorialResponse>> detalle(@Valid @RequestBody DetalleTransaccionRequest request) {
        log.info("Petición POST /api/v1/transacciones/detalle (upc {})", request.getUpc());
        TransaccionHistorialResponse detalle = transaccionService.detalle(request.getUpc(), controlAcceso.usuarioActual());
        return ResponseEntity.ok(RespuestaApi.exito("Detalle del pago", detalle));
    }

    @Operation(
            summary = "Ticket del pago en PDF",
            description = "Comprobante en PDF de un pago EXITOSO del cliente autenticado (también se envía por correo al "
                    + "aplicarse). Un pago rechazado o pendiente responde 422; uno de otro cliente, 404."
    )
    @ApiResponse(responseCode = "200", description = "PDF del ticket",
            content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE))
    @PostMapping(value = "/ticket", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {MediaType.APPLICATION_PDF_VALUE, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<byte[]> ticket(@Valid @RequestBody DetalleTransaccionRequest request) {
        log.info("Petición POST /api/v1/transacciones/ticket (upc {})", request.getUpc());
        byte[] pdf = ticketService.generar(request.getUpc(), controlAcceso.usuarioActual());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("ticket-" + request.getUpc() + ".pdf").build().toString())
                .body(pdf);
    }
}
