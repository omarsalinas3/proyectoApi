package com.proyecto.servicios.model.referencia.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Resultado de una referencia validada. El folio se envía después al pagar.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Referencia validada")
public class VerificacionReferenciaResponse {

    @Schema(description = "Folio de la verificación; se envía como folioVerificacion al pagar",
            example = "0b9f6c1e-4a3d-4e2b-9a7c-5d1e2f3a4b5c")
    private String folioVerificacion;

    @Schema(description = "true si GestoPago verificó la referencia en línea; false si el servicio no ofrece consulta "
            + "y solo se validó el formato", example = "true")
    private boolean consultadaEnLinea;

    @Schema(description = "Saldo pendiente que reporta GestoPago (positivo = adeudo, 0 = al corriente, negativo = a favor)",
            example = "1034.50")
    private BigDecimal saldo;

    @Schema(description = "Mensaje para mostrar al usuario", example = "Referencia Valida")
    private String mensaje;

    private Integer idServicio;

    @Schema(description = "Producto con el que se paga este servicio (tipoFront 2)", example = "205")
    private Long idProductoPago;

    private String servicio;

    private String producto;

    private String logoUrl;

    private String referencia;

    @Schema(description = "Hasta cuándo se puede usar el folio para pagar")
    private OffsetDateTime expiraEn;
}
