package com.proyecto.servicios.model.transaccion.request;

import com.proyecto.servicios.model.common.RequestEstricto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Pide el código que autoriza un pago; llega al correo del cliente y solo sirve para este producto y monto.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Producto y monto del pago que se va a autorizar")
public class CodigoPagoRequest extends RequestEstricto {

    @Schema(description = "idProducto del catálogo (el mismo que se enviará en POST /api/v1/transacciones)", example = "582",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "El idProducto es obligatorio")
    @Positive(message = "El idProducto debe ser un número entero mayor a 0")
    private Long idProducto;

    @Schema(description = "Monto del pago (el mismo que se enviará en POST /api/v1/transacciones)", example = "10.00",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "El monto es obligatorio")
    @DecimalMin(value = "0.01", message = "El monto debe ser mayor a 0")
    @DecimalMax(value = "99999.99", message = "El monto no debe exceder 99,999.99")
    @Digits(integer = 5, fraction = 2, message = "El monto debe tener como máximo 2 decimales")
    private BigDecimal monto;
}
