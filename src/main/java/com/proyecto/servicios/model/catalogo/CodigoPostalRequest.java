package com.proyecto.servicios.model.catalogo;

import com.proyecto.servicios.model.common.RequestEstricto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Código postal a consultar en el catálogo.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Código postal de México")
public class CodigoPostalRequest extends RequestEstricto {

    @Schema(description = "Código postal de 5 dígitos", example = "06700", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "El código postal es obligatorio")
    @Pattern(regexp = "^\\d{5}$", message = "El código postal debe contener exactamente 5 dígitos numéricos")
    private String codigoPostal;
}
