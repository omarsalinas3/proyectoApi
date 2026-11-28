package com.proyecto.servicios.model.catalogo;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/**
 * Catálogos del formulario de registro.
 *
 * @param ocupaciones   ocupaciones para el desplegable; «Otra» permite escribirla.
 * @param rangosIngreso tabulador de ingreso mensual.
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Schema(description = "Catálogos del formulario de registro")
public record CatalogoRegistroResponse(List<String> ocupaciones, List<RangoIngreso> rangosIngreso) {

    /** Rango del tabulador de ingresos: se envía {@code clave} en rangoIngreso y el ingreso debe caer dentro. */
    @Schema(description = "Rango del tabulador de ingreso mensual")
    public record RangoIngreso(
            @Schema(example = "DE_10000_A_20000") String clave,
            @Schema(example = "Más de $10,000 a $20,000") String etiqueta,
            @Schema(example = "10000.01") BigDecimal minimo,
            @Schema(example = "20000.00") BigDecimal maximo) {
    }
}
