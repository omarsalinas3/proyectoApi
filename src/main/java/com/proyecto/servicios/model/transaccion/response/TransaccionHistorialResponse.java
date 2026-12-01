package com.proyecto.servicios.model.transaccion.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Operación del historial. En la lista se envían los datos principales; en el detalle, además, la cuenta, la
 * comisión, el código del proveedor y la fecha de la última actualización.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Operación del historial de pagos")
public class TransaccionHistorialResponse {

    @Schema(description = "Identificador de la operación (UPC); se usa para consultar el detalle", example = "TX4K9Z2M7Q")
    private String upc;

    @Schema(description = "Fecha de la operación")
    private OffsetDateTime fecha;

    @Schema(description = "EXITOSA, RECHAZADA, PENDIENTE o PENDIENTE_CONFIRMACION", example = "EXITOSA")
    private EstatusTransaccionEnum estatus;

    private Integer idServicio;

    private Long idProducto;

    @Schema(description = "Nombre del servicio o proveedor", example = "Telcel")
    private String servicio;

    @Schema(description = "Nombre del producto", example = "Telcel $10")
    private String producto;

    private String categoria;

    @Schema(description = "Logotipo del proveedor (URL pública de GestoPago)")
    private String logoUrl;

    @Schema(description = "Referencia pagada (pagos de servicio)", example = "25720381")
    private String referencia;

    @Schema(description = "Teléfono recargado (recargas)", example = "5555555551")
    private String telefono;

    @Schema(description = "Importe pagado", example = "10.00")
    private BigDecimal monto;

    @Schema(description = "Folio: número de autorización de GestoPago, cuando lo entregó", example = "100024988")
    private String folio;

    @Schema(description = "Número de transacción de GestoPago (ID_TX)", example = "291437188")
    private Long idTransaccionProveedor;

    @Schema(description = "Mensaje de GestoPago", example = "Operacion realizada con exito")
    private String mensajeProveedor;

    // ---- Solo en el detalle
    private String codigoProveedor;

    @Schema(description = "Leyenda del producto en el catálogo (indicaciones y condiciones del servicio)",
            example = "Recarga de tiempo aire Telcel. El saldo se abona al número indicado en unos minutos.")
    private String leyenda;

    private String numCuenta;

    private BigDecimal comision;

    private OffsetDateTime fechaActualizacion;
}
