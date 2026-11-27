package com.proyecto.servicios.controller;

import com.proyecto.servicios.model.common.RespuestaApi;
import com.proyecto.servicios.model.referencia.request.VerificarReferenciaRequest;
import com.proyecto.servicios.model.referencia.response.VerificacionReferenciaResponse;
import com.proyecto.servicios.security.ControlAcceso;
import com.proyecto.servicios.service.ReferenciaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Validación de referencias antes de pagar un servicio.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/referencias")
@RequiredArgsConstructor
@Tag(name = "Referencias", description = "Validación de referencias de pago con GestoPago (verifyReference)")
@SecurityRequirement(name = "bearerAuth")
public class ReferenciaController {

    private final ReferenciaService referenciaService;
    private final ControlAcceso controlAcceso;

    @Operation(
            summary = "Validar referencia de pago",
            description = "Valida el formato de la referencia y, si el servicio ofrece consulta en línea (producto tipoFront 4), "
                    + "la verifica con verifyReference de GestoPago, que devuelve el saldo pendiente. Devuelve el folio que "
                    + "se envía como folioVerificacion al pagar; tiene vigencia de 15 minutos."
    )
    @ApiResponse(responseCode = "200", description = "Referencia válida")
    @ApiResponse(responseCode = "422", description = "Referencia inválida, producto inexistente o que no se paga con referencia")
    @ApiResponse(responseCode = "502", description = "GestoPago no pudo verificar la referencia")
    @PostMapping(value = "/verificar", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<VerificacionReferenciaResponse>> verificar(@Valid @RequestBody VerificarReferenciaRequest request) {
        log.info("Petición POST /api/v1/referencias/verificar (servicio {}, producto {})", request.getIdServicio(), request.getIdProducto());
        VerificacionReferenciaResponse verificacion = referenciaService.verificar(request, controlAcceso.usuarioActual());
        return ResponseEntity.ok(RespuestaApi.exito("Referencia válida", verificacion));
    }
}
