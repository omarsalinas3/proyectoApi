package com.proyecto.servicios.model.transaccion.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Código de autorización de un pago enviado al correo del cliente.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Código de autorización del pago enviado al correo")
public class CodigoPagoResponse implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "Enviar como desafioCodigo en POST /api/v1/transacciones", example = "6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f")
    private String desafioId;

    @Schema(description = "Correo (enmascarado) al que se envió el código", example = "om***@gmail.com")
    private String destino;

    @Schema(description = "Segundos de vigencia del código", example = "300")
    private Long expiraEnSegundos;

    @Schema(description = "Segundos que faltan para poder pedir otro código", example = "60")
    private Long reenvioDisponibleEnSegundos;
}
