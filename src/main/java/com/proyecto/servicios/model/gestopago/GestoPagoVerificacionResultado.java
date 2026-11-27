package com.proyecto.servicios.model.gestopago;

import java.math.BigDecimal;

/**
 * Respuesta de {@code verifyReference.do}: código ("01" = referencia válida), texto y saldo de la referencia.
 *
 * @param codigo código de GestoPago.
 * @param texto  descripción de GestoPago.
 * @param saldo  saldo pendiente de la referencia (positivo = adeudo, 0 = al corriente, negativo = a favor).
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public record GestoPagoVerificacionResultado(String codigo, String texto, BigDecimal saldo) {

    /** La referencia no existe o no corresponde al servicio ("Invalid Reference"). */
    public static final String CODIGO_REFERENCIA_INVALIDA = "02";

    public boolean esValida() {
        return GestoPagoTxResultado.CODIGO_EXITO.equals(codigo);
    }

    public boolean esReferenciaInvalida() {
        return CODIGO_REFERENCIA_INVALIDA.equals(codigo);
    }
}
