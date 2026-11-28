package com.proyecto.servicios.model.cliente.request;

import com.proyecto.servicios.model.common.RequestEstricto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Pide otro código para el mismo desafío (confirmación del correo o autorización de un pago).
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Reenvío de un código de verificación")
public class ReenviarCodigoRequest extends RequestEstricto {

    @Schema(description = "desafioId del código pendiente", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f")
    @NotBlank(message = "El desafioId es obligatorio")
    @Pattern(regexp = "^[0-9a-fA-F-]{36}$", message = "El desafioId no tiene un formato válido")
    private String desafioId;
}
