package com.proyecto.servicios.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convierte el texto que devuelve GestoPago en un motivo corto y presentable para el cliente (ticket, correo,
 * detalle y mensajes de error). Algunas respuestas traen volcados internos —por ejemplo la validación de origen
 * con la lista de IP permitidas— que no deben mostrarse; la respuesta completa queda guardada en la transacción
 * (respuesta_gestopago) para auditoría.
 */
public final class MensajeProveedor {

    /** Largo máximo del motivo que se muestra. */
    public static final int MAXIMO = 160;

    static final String ORIGEN_NO_AUTORIZADO = "El procesador de pagos no autorizó el origen de la operación";
    static final String SIN_DESCRIPCION = "El procesador de pagos no dio una descripción del rechazo";

    private static final Pattern CAMPO_MESSAGE = Pattern.compile("message=([^,}]+)");

    private MensajeProveedor() {
    }

    public static String limpiar(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String t = texto.replaceAll("\\s+", " ").trim();
        if (t.contains("validIPS") || t.contains("isValid=false") || t.contains("validationCompleted=false")) {
            return ORIGEN_NO_AUTORIZADO;
        }
        if (t.startsWith("{") || t.startsWith("[")) {
            Matcher m = CAMPO_MESSAGE.matcher(t);
            return m.find() && !m.group(1).isBlank() ? recortar(m.group(1).trim()) : SIN_DESCRIPCION;
        }
        return recortar(t);
    }

    private static String recortar(String t) {
        return t.length() <= MAXIMO ? t : t.substring(0, MAXIMO - 1).trim() + "…";
    }
}
