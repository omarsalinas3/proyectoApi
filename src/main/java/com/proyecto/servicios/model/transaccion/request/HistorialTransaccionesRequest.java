package com.proyecto.servicios.model.transaccion.request;

import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.model.common.RequestEstricto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * Filtros y paginación del historial de pagos del cliente autenticado.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
@Schema(description = "Consulta del historial de pagos (siempre del cliente autenticado)")
public class HistorialTransaccionesRequest extends RequestEstricto {

    @Schema(description = "Número de página (inicia en 0)", example = "0", defaultValue = "0")
    @Min(value = 0, message = "La página debe ser 0 o mayor")
    @Builder.Default
    private Integer pagina = 0;

    @Schema(description = "Elementos por página (1 a 50)", example = "10", defaultValue = "10")
    @Min(value = 1, message = "El tamaño de página debe ser al menos 1")
    @Max(value = 50, message = "El tamaño de página no debe exceder 50")
    @Builder.Default
    private Integer tamanio = 10;

    @Schema(description = "Filtrar por estatus (opcional)", example = "EXITOSA")
    private EstatusTransaccionEnum estatus;
}
