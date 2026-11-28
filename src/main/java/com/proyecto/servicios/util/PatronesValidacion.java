package com.proyecto.servicios.util;

import com.proyecto.servicios.model.cliente.response.ClienteResponse;

/**
 * Expresiones regulares y mensajes compartidos para validar identificadores recibidos en la URL
 * (ID, CURP, RFC y número de cuenta) antes de ejecutar la lógica de negocio.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public final class PatronesValidacion {

    public static final String MENSAJE_ID = "El id del cliente debe ser un número entero mayor a 0";

    /**
     * Estructura de la CURP. La clave de entidad federativa (posiciones 12 y 13) se valida aparte con
     * {@link #CURP_ENTIDAD}: una CURP válida cumple ambos patrones. Separarlos mantiene cada expresión legible.
     */
    public static final String CURP =
            "(?i)^[A-Z][AEIOUX][A-Z]{2}\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])[HM][A-Z]{2}[B-DF-HJ-NP-TV-Z]{3}[0-9A-Z]\\d$";
    /** Clave de entidad federativa de la CURP (AS, BC, BS, CC, CL, CM, CS, CH, DF, DG, GT, GR, HG, JC, MC, MN, MS, NT,
     * NL, OC, PL, QT, QR, SP, SL, SR, TC, TS, TL, VZ, YN, ZS o NE para nacidos en el extranjero). */
    public static final String CURP_ENTIDAD =
            "(?i)^.{11}(AS|B[CS]|C[CHLMS]|D[FG]|G[RT]|HG|JC|M[CNS]|N[ELT]|OC|PL|Q[RT]|S[LPR]|T[CLS]|VZ|YN|ZS).*$";
    public static final String MENSAJE_CURP =
            "La CURP debe contener 18 caracteres con el formato oficial (ej. HELC950815HDFRPR03)";

    public static final String RFC = "(?i)^[A-Z&Ñ]{3,4}\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])[A-Z0-9]{3}$";
    public static final String MENSAJE_RFC =
            "El RFC debe contener 12 o 13 caracteres con el formato oficial del SAT (ej. HELC950815ABC)";

    public static final String NUMERO_CUENTA = "^\\d{16}$";
    public static final String MENSAJE_NUMERO_CUENTA = "El número de cuenta debe contener exactamente 16 dígitos numéricos";

    /**
     * Longitud máxima de nombre, segundo nombre y cada apellido: el nombre más largo documentado en México
     * («Brhadaranyakopanishadvivekachudamani», registrado en Coahuila) tiene 36 letras; los apellidos compuestos más
     * largos citados (ej. «Montemayor de la Garza») tienen 22 caracteres.
     */
    public static final int NOMBRE_MAX = 36;

    private static final String LETRAS = "a-zA-ZáéíóúÁÉÍÓÚñÑüÜ";

    // Cuantificadores posesivos (++ y *+): evitan el retroceso que con textos largos congelaba la validación o
    // provocaba StackOverflowError. @Size no protege, porque el validador evalúa todas las reglas del campo.
    public static final String NACIONALIDAD = "^[" + LETRAS + "]++(?: [" + LETRAS + "]++)*+$";
    public static final String OCUPACION = "^[" + LETRAS + "][" + LETRAS + " .,-]*+$";
    // Usuario sin punto al inicio/final ni puntos seguidos; dominio con etiquetas que no empiezan ni terminan en guion y
    // una extensión de 2 a 24 letras (ej. ana.p@mi-dominio.com.mx).
    public static final String CORREO = "^(?!\\.)(?!.*\\.\\.)[A-Za-z0-9._%+-]{1,64}+(?<!\\.)@"
            + "(?:(?!-)[A-Za-z0-9-]{1,63}+(?<!-)\\.)++[A-Za-z]{2,24}+$";

    // (?u) hace que ignorar mayúsculas también aplique a letras acentuadas: sin él se rechazaba "unión libre"
    public static final String ESTADO_CIVIL = "(?iu)^(SOLTERO|SOLTERA|CASADO|CASADA|UNI[OÓ]N[ _]?LIBRE|CONCUBINATO"
            + "|DIVORCIADO|DIVORCIADA|VIUDO|VIUDA)$";

    private PatronesValidacion() {
    }

    /**
     * Indica si el número de cuenta pertenece al cliente indicado.
     */
    public static boolean esCuentaDe(ClienteResponse cliente, String numeroCuenta) {
        return cliente != null && cliente.getCuenta() != null
                && numeroCuenta != null && numeroCuenta.equals(cliente.getCuenta().getNumeroCuenta());
    }
}
