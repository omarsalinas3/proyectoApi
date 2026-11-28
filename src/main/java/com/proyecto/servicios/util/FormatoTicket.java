package com.proyecto.servicios.util;

import com.proyecto.servicios.entity.cliente.UsuarioEntity;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Formatos del ticket de pago y de su correo (moneda en pesos mexicanos, nombre del titular, cuenta enmascarada).
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public final class FormatoTicket {

    public static final String SIN_DATO = "—";
    private static final Locale MEXICO = Locale.forLanguageTag("es-MX");

    private FormatoTicket() {
    }

    /** {@code 1234.5} → {@code $1,234.50}. */
    public static String moneda(BigDecimal monto) {
        return monto == null ? SIN_DATO : NumberFormat.getCurrencyInstance(MEXICO).format(monto);
    }

    /** Nombre, segundo nombre y apellidos que existan, separados por un espacio. */
    public static String nombreCompleto(UsuarioEntity usuario) {
        if (usuario == null) {
            return null;
        }
        return Stream.of(usuario.getNombre(), usuario.getSegundoNombre(), usuario.getApellidoPaterno(), usuario.getApellidoMaterno())
                .filter(p -> p != null && !p.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(" "));
    }

    /** Solo los últimos 4 dígitos de la cuenta. */
    public static String cuentaEnmascarada(String numeroCuenta) {
        if (numeroCuenta == null || numeroCuenta.length() < 4) {
            return SIN_DATO;
        }
        return "•••• " + numeroCuenta.substring(numeroCuenta.length() - 4);
    }
}
