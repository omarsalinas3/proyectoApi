package com.proyecto.servicios.model.catalogo;

import com.proyecto.servicios.model.common.RequestEstricto;
import com.proyecto.servicios.util.PatronesValidacion;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Datos del registro que deben ser únicos y que el formulario revisa mientras el usuario escribe.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Correo y/o usuario a revisar antes de registrarse")
public class DisponibilidadRequest extends RequestEstricto {

    @Schema(description = "Correo electrónico", example = "ana.lopez@gmail.com")
    @Size(max = 100, message = "El correo no debe exceder 100 caracteres")
    @Pattern(regexp = PatronesValidacion.CORREO, message = "El correo no tiene un formato válido")
    private String correo;

    @Schema(description = "Nombre de usuario de acceso", example = "ana.lopez")
    @Pattern(regexp = "^[A-Za-z0-9._-]{4,50}$",
            message = "El usuario debe tener entre 4 y 50 caracteres: letras, números, punto, guion o guion bajo")
    private String username;

    @Schema(hidden = true)
    @AssertTrue(message = "Indica el correo o el usuario a revisar")
    public boolean isAlgunDato() {
        return (correo != null && !correo.isBlank()) || (username != null && !username.isBlank());
    }
}
