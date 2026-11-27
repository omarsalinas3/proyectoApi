package com.proyecto.servicios.enums;

/**
 * Qué puede hacer el usuario con un producto del catálogo, según su {@code tipoFront} en GestoPago.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public enum TipoOperacionEnum {

    /** tipoFront 1: se captura el teléfono (recargas, tarjetas de regalo). */
    RECARGA,
    /** tipoFront 2: se captura la referencia del recibo y el monto (luz, agua, teléfono fijo...). */
    PAGO_SERVICIO,
    /** tipoFront 4: producto de consulta que GestoPago usa para verificar una referencia; no se paga con él. */
    CONSULTA_REFERENCIA,
    /** Otros tipos (cash-in, transferencias...) que esta plataforma no opera. */
    NO_DISPONIBLE;

    public static final int TIPO_FRONT_RECARGA = 1;
    public static final int TIPO_FRONT_PAGO_SERVICIO = 2;
    public static final int TIPO_FRONT_CONSULTA_REFERENCIA = 4;

    public static TipoOperacionEnum desde(Integer tipoFront) {
        if (tipoFront == null) {
            return NO_DISPONIBLE;
        }
        return switch (tipoFront) {
            case TIPO_FRONT_RECARGA -> RECARGA;
            case TIPO_FRONT_PAGO_SERVICIO -> PAGO_SERVICIO;
            case TIPO_FRONT_CONSULTA_REFERENCIA -> CONSULTA_REFERENCIA;
            default -> NO_DISPONIBLE;
        };
    }
}
