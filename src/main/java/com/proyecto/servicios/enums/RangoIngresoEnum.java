package com.proyecto.servicios.enums;

import com.proyecto.servicios.exception.ValidacionNegocioException;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Optional;

/**
 * Tabulador de ingreso mensual (MXN) del formulario de registro. El cliente elige un rango y captura su ingreso: el
 * monto debe caer dentro del rango elegido para que no haya discrepancias entre ambos datos.
 *
 * <p>Los límites son inclusivos en el máximo: 10,000.00 pertenece a «$5,000 a $10,000».</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Getter
public enum RangoIngresoEnum {
    HASTA_5000("Hasta $5,000", "0.01", "5000.00"),
    DE_5000_A_10000("Más de $5,000 a $10,000", "5000.01", "10000.00"),
    DE_10000_A_20000("Más de $10,000 a $20,000", "10000.01", "20000.00"),
    DE_20000_A_35000("Más de $20,000 a $35,000", "20000.01", "35000.00"),
    DE_35000_A_50000("Más de $35,000 a $50,000", "35000.01", "50000.00"),
    DE_50000_A_80000("Más de $50,000 a $80,000", "50000.01", "80000.00"),
    DE_80000_A_150000("Más de $80,000 a $150,000", "80000.01", "150000.00"),
    MAS_DE_150000("Más de $150,000", "150000.01", "9999999.99");

    /** Ingreso mensual máximo que se acepta en el registro. */
    public static final String MAXIMO = "9999999.99";

    private final String etiqueta;
    private final BigDecimal minimo;
    private final BigDecimal maximo;

    RangoIngresoEnum(String etiqueta, String minimo, String maximo) {
        this.etiqueta = etiqueta;
        this.minimo = new BigDecimal(minimo);
        this.maximo = new BigDecimal(maximo);
    }

    public boolean contiene(BigDecimal monto) {
        return monto != null && monto.compareTo(minimo) >= 0 && monto.compareTo(maximo) <= 0;
    }

    /** Rango al que pertenece el monto (para sugerirlo en el formulario). */
    public static Optional<RangoIngresoEnum> paraMonto(BigDecimal monto) {
        return Arrays.stream(values()).filter(r -> r.contiene(monto)).findFirst();
    }

    /**
     * Valida que el ingreso capturado corresponda al rango elegido. Sin rango (clientes anteriores) no se valida.
     *
     * @throws ValidacionNegocioException si el rango no existe o el ingreso no cae dentro de él.
     */
    public static void validar(String clave, BigDecimal ingreso) {
        if (clave == null || clave.isBlank()) {
            return;
        }
        RangoIngresoEnum rango = Arrays.stream(values())
                .filter(r -> r.name().equalsIgnoreCase(clave.trim()))
                .findFirst()
                .orElseThrow(() -> new ValidacionNegocioException("El rango de ingreso «" + clave
                        + "» no existe; elige uno del catálogo GET /api/v1/catalogos/registro"));
        if (!rango.contiene(ingreso)) {
            String sugerido = paraMonto(ingreso).map(r -> "; corresponde a «" + r.getEtiqueta() + "»").orElse("");
            throw new ValidacionNegocioException("El ingreso mensual no coincide con el rango elegido («"
                    + rango.getEtiqueta() + "»)" + sugerido);
        }
    }
}
