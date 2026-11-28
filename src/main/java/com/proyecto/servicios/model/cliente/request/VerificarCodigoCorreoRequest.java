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
import lombok.ToString;

/**
 * Confirmación del correo: el código de 6 dígitos que llegó al correo del cliente.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Código de confirmación del correo")
public class VerificarCodigoCorreoRequest extends RequestEstricto {

    @Schema(description = "desafioId que devolvió el registro o POST /api/v1/auth/login", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f")
    @NotBlank(message = "El desafioId es obligatorio")
    @Pattern(regexp = "^[0-9a-fA-F-]{36}$", message = "El desafioId no tiene un formato válido")
    private String desafioId;

    @Schema(description = "Código de 6 dígitos", requiredMode = Schema.RequiredMode.REQUIRED, example = "482913")
    @NotBlank(message = "El código de verificación es obligatorio")
    @Pattern(regexp = "^\\d{6}$", message = "El código de verificación debe contener exactamente 6 dígitos")
    @ToString.Exclude
    private String codigo;
}
