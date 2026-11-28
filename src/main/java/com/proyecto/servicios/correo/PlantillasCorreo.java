package com.proyecto.servicios.correo;

import org.springframework.web.util.HtmlUtils;

import java.util.List;

/**
 * Textos de los correos. Todo dato del cliente se escapa antes de insertarlo en el HTML.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public final class PlantillasCorreo {

    private static final String ESTILO_CAJA = "font-family:Arial,Helvetica,sans-serif;max-width:480px;margin:0 auto;"
            + "padding:24px;border:1px solid #e2e8f0;border-radius:12px;color:#1e293b";

    private PlantillasCorreo() {
    }

    /** Correo de bienvenida con el código para confirmar el correo recién registrado. */
    public static MensajeCorreo codigoRegistro(String para, String nombre, String codigo, long minutosVigencia) {
        String saludo = saludo(nombre);
        String html = "<div style=\"" + ESTILO_CAJA + "\">"
                + "<h2 style=\"margin-top:0\">Confirma tu correo</h2>"
                + "<p>" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p>Gracias por registrarte en Banco Fiera. Escribe este código en la app para confirmar que este "
                + "correo es tuyo:</p>"
                + "<p style=\"font-size:32px;font-weight:bold;letter-spacing:8px;text-align:center;margin:24px 0\">"
                + HtmlUtils.htmlEscape(codigo) + "</p>"
                + "<p>Vence en " + minutosVigencia + " minutos. A este correo te enviaremos también los códigos para "
                + "autorizar tus pagos y los tickets de tus pagos.</p>"
                + "<p style=\"color:#64748b;font-size:13px\">Si no creaste esta cuenta, ignora este correo.</p></div>";
        String texto = saludo + "\n\nTu código para confirmar tu correo es: " + codigo + "\nVence en " + minutosVigencia
                + " minutos.\nSi no creaste esta cuenta, ignora este correo.";
        return new MensajeCorreo(para, nombre, "Confirma tu correo: " + codigo, html, texto, List.of());
    }

    /** Código para autorizar un pago; muestra qué se está autorizando para que el cliente lo compare. */
    public static MensajeCorreo codigoPago(String para, String nombre, String codigo, String concepto, String monto,
                                           long minutosVigencia) {
        String saludo = saludo(nombre);
        String html = "<div style=\"" + ESTILO_CAJA + "\">"
                + "<h2 style=\"margin-top:0\">Autoriza tu pago</h2>"
                + "<p>" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p>Usa este código para autorizar el pago de <strong>" + HtmlUtils.htmlEscape(concepto)
                + "</strong> por <strong>" + HtmlUtils.htmlEscape(monto) + "</strong>:</p>"
                + "<p style=\"font-size:32px;font-weight:bold;letter-spacing:8px;text-align:center;margin:24px 0\">"
                + HtmlUtils.htmlEscape(codigo) + "</p>"
                + "<p>Vence en " + minutosVigencia + " minutos y solo sirve para un pago.</p>"
                + "<p style=\"color:#64748b;font-size:13px\">Si no estás haciendo este pago, no compartas el código y cambia "
                + "tu contraseña.</p></div>";
        String texto = saludo + "\n\nTu código para autorizar el pago de " + concepto + " por " + monto + " es: " + codigo
                + "\nVence en " + minutosVigencia + " minutos y solo sirve para un pago.";
        return new MensajeCorreo(para, nombre, "Código para autorizar tu pago: " + codigo, html, texto, List.of());
    }

    /** Comprobante de un pago exitoso con el ticket en PDF adjunto. */
    public static MensajeCorreo ticketDePago(String para, String nombre, String concepto, String monto, String folio,
                                             String upc, byte[] pdf) {
        String saludo = saludo(nombre);
        String html = "<div style=\"" + ESTILO_CAJA + "\">"
                + "<h2 style=\"margin-top:0\">Pago exitoso</h2>"
                + "<p>" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p>Tu pago de <strong>" + HtmlUtils.htmlEscape(concepto) + "</strong> por <strong>"
                + HtmlUtils.htmlEscape(monto) + "</strong> se aplicó correctamente.</p>"
                + "<p>Folio de autorización: <strong>" + HtmlUtils.htmlEscape(folio) + "</strong><br>"
                + "Operación: " + HtmlUtils.htmlEscape(upc) + "</p>"
                + "<p>Adjuntamos tu ticket en PDF. También puedes descargarlo desde el historial de la app.</p></div>";
        String texto = saludo + "\n\nTu pago de " + concepto + " por " + monto + " se aplicó correctamente.\nFolio: "
                + folio + "\nOperación: " + upc + "\nAdjuntamos tu ticket en PDF.";
        return new MensajeCorreo(para, nombre, "Ticket de tu pago " + upc, html, texto,
                List.of(new MensajeCorreo.Adjunto("ticket-" + upc + ".pdf", pdf)));
    }

    /** Comprobante de un pago rechazado por el proveedor, con el motivo y el ticket en PDF adjunto. */
    public static MensajeCorreo ticketDeRechazo(String para, String nombre, String concepto, String monto, String codigo,
                                                String upc, byte[] pdf) {
        String saludo = saludo(nombre);
        String html = "<div style=\"" + ESTILO_CAJA + "\">"
                + "<h2 style=\"margin-top:0;color:#b91c1c\">Operación rechazada</h2>"
                + "<p>" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p>Tu pago de <strong>" + HtmlUtils.htmlEscape(concepto) + "</strong> por <strong>"
                + HtmlUtils.htmlEscape(monto) + "</strong> fue rechazado por el proveedor y <strong>no se hizo ningún "
                + "cargo</strong> a tu cuenta.</p>"
                + "<p>Operación: <strong>" + HtmlUtils.htmlEscape(upc) + "</strong><br>"
                + "Código de respuesta: " + HtmlUtils.htmlEscape(codigo) + "</p>"
                + "<p>Adjuntamos el comprobante en PDF con el motivo y el teléfono de aclaraciones.</p></div>";
        String texto = saludo + "\n\nTu pago de " + concepto + " por " + monto + " fue rechazado y no se hizo ningún cargo."
                + "\nOperación: " + upc + "\nCódigo de respuesta: " + codigo + "\nAdjuntamos el comprobante en PDF.";
        return new MensajeCorreo(para, nombre, "Operación rechazada " + upc, html, texto,
                List.of(new MensajeCorreo.Adjunto("ticket-" + upc + ".pdf", pdf)));
    }

    private static String saludo(String nombre) {
        return nombre == null || nombre.isBlank() ? "Hola:" : "Hola, " + nombre.trim() + ":";
    }
}
