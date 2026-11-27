package com.proyecto.servicios.model.referencia.request;

import com.proyecto.servicios.model.common.RequestEstricto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Petición para validar la referencia de un pago de servicio antes de pagar.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Referencia a validar para el servicio seleccionado")
public class VerificarReferenciaRequest extends RequestEstricto {

    @Schema(description = "idServicio del catálogo", example = "108", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "El idServicio es obligatorio")
    @Positive(message = "El idServicio debe ser un número entero mayor a 0")
    private Integer idServicio;

    @Schema(description = "idProducto del catálogo: el producto de pago (tipoFront 2) o su producto de consulta (tipoFront 4)",
            example = "272", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "El idProducto es obligatorio")
    @Positive(message = "El idProducto debe ser un número entero mayor a 0")
    private Long idProducto;

    @Schema(description = "Referencia impresa en el recibo (1 a 100 caracteres alfanuméricos)", example = "5610440665",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "La referencia es obligatoria")
    @Pattern(regexp = "^[A-Za-z0-9]{1,100}$", message = "La referencia debe tener entre 1 y 100 caracteres alfanuméricos (sin espacios)")
    private String referencia;
}
