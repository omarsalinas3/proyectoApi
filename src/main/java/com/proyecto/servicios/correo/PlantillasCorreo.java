package com.proyecto.servicios.correo;

import org.springframework.web.util.HtmlUtils;

import java.util.List;

/**
 * Plantillas HTML y texto plano de los correos transaccionales con la identidad visual de Banco Fiera
 * (verde selva {@code #0b6b3a}, acento dorado {@code #e0b53b} y tarjetas limpias).
 * Todo dato del cliente se escapa antes de insertarlo en el HTML.
 *
 * @author Equipo de Desarrollo
 * @version 2.0
 */
public final class PlantillasCorreo {

    private static final String ESTILO_FONDO = "background-color:#f6f7fb;padding:28px 14px;"
            + "font-family:'Inter',-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Arial,sans-serif;color:#0f172a";

    private static final String ESTILO_TARJETA = "max-width:520px;margin:0 auto;background-color:#ffffff;"
            + "border:1px solid #e2e8f0;border-radius:16px;overflow:hidden;"
            + "box-shadow:0 4px 16px rgba(15,23,42,0.06)";

    private static final String ESTILO_ENCABEZADO = "background:linear-gradient(135deg,#0b6b3a 0%,#08552e 100%);"
            + "padding:22px 28px;border-bottom:3px solid #e0b53b";

    private static final String ESTILO_CUERPO = "padding:28px;line-height:1.6;font-size:15px;color:#1e293b";

    private static final String ESTILO_CAJA_CODIGO = "background-color:#e7f4ec;border:2px dashed #0b6b3a;"
            + "border-radius:12px;padding:18px 16px;margin:24px 0;text-align:center";

    private static final String ESTILO_CODIGO = "font-size:34px;font-weight:800;letter-spacing:10px;"
            + "color:#0b6b3a;font-family:ui-monospace,'Cascadia Code',Consolas,monospace;margin:0";

    private static final String ESTILO_RESUMEN = "background-color:#f8fafc;border:1px solid #e2e8f0;"
            + "border-radius:12px;padding:16px 18px;margin:20px 0;font-size:14px";

    private static final String ESTILO_PIE = "background-color:#f8fafc;padding:16px 28px;"
            + "border-top:1px solid #e2e8f0;font-size:12px;color:#64748b;text-align:center";

    private PlantillasCorreo() {
    }

    private static String envolver(String subtitulo, String etiquetaColor, String etiquetaTexto, String contenidoCuerpo) {
        return "<div style=\"" + ESTILO_FONDO + "\">"
                + "<div style=\"" + ESTILO_TARJETA + "\">"
                + "<div style=\"" + ESTILO_ENCABEZADO + "\">"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\"><tr>"
                + "<td>"
                + "<span style=\"display:inline-block;background-color:#ffffff;color:#0b6b3a;font-weight:900;"
                + "font-size:18px;width:32px;height:32px;line-height:32px;text-align:center;border-radius:9px;"
                + "margin-right:10px;vertical-align:middle\">F</span>"
                + "<span style=\"color:#ffffff;font-size:20px;font-weight:800;vertical-align:middle;letter-spacing:-0.3px\">"
                + "Banco <span style=\"color:#e0b53b\">Fiera</span></span>"
                + "</td>"
                + "<td align=\"right\">"
                + "<span style=\"display:inline-block;background-color:" + etiquetaColor + ";color:#ffffff;"
                + "font-size:11px;font-weight:700;padding:4px 10px;border-radius:999px;text-transform:uppercase;"
                + "letter-spacing:0.5px\">" + etiquetaTexto + "</span>"
                + "</td>"
                + "</tr></table>"
                + "<p style=\"color:#d1fae5;font-size:13px;margin:8px 0 0 0\">" + subtitulo + "</p>"
                + "</div>"
                + "<div style=\"" + ESTILO_CUERPO + "\">"
                + contenidoCuerpo
                + "</div>"
                + "<div style=\"" + ESTILO_PIE + "\">"
                + "<strong>Banco Fiera</strong> · Banca digital y pago de servicios<br>"
                + "Por tu seguridad, Banco Fiera nunca te pedirá tu contraseña ni tus códigos por teléfono o chat."
                + "</div>"
                + "</div></div>";
    }

    /** Correo de bienvenida con el código para confirmar el correo recién registrado. */
    public static MensajeCorreo codigoRegistro(String para, String nombre, String codigo, long minutosVigencia) {
        String saludo = saludo(nombre);
        String cuerpo = "<h2 style=\"margin:0 0 12px 0;color:#0f172a;font-size:21px\">Confirma tu correo electrónico</h2>"
                + "<p style=\"margin:0 0 12px 0\">" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p style=\"margin:0 0 16px 0\">Gracias por abrir tu cuenta en <strong>Banco Fiera</strong>. "
                + "Ingresa el siguiente código de verificación en la aplicación para activar tu acceso:</p>"
                + "<div style=\"" + ESTILO_CAJA_CODIGO + "\">"
                + "<div style=\"font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:1px;color:#08552e;margin-bottom:6px\">"
                + "Código de confirmación</div>"
                + "<p style=\"" + ESTILO_CODIGO + "\">" + HtmlUtils.htmlEscape(codigo) + "</p>"
                + "<div style=\"font-size:12px;color:#047857;margin-top:8px\">Vigencia: <strong>"
                + minutosVigencia + " minutos</strong></div>"
                + "</div>"
                + "<p style=\"margin:0 0 14px 0;font-size:14px;color:#334155\">A este correo verificado te enviaremos "
                + "también los códigos de seguridad para autorizar tus operaciones y tus comprobantes en PDF.</p>"
                + "<p style=\"margin:0;color:#64748b;font-size:13px\">Si tú no solicitaste la apertura de esta cuenta, "
                + "puedes ignorar este mensaje de forma segura.</p>";
        String html = envolver("Activación y verificación de cuenta", "#047857", "Seguridad", cuerpo);
        String texto = saludo + "\n\nTu código para confirmar tu correo es: " + codigo + "\nVence en " + minutosVigencia
                + " minutos.\nSi no creaste esta cuenta, ignora este correo.";
        return new MensajeCorreo(para, nombre, "Confirma tu correo: " + codigo, html, texto, List.of());
    }

    /** Código para autorizar un pago; muestra qué se está autorizando para que el cliente lo compare. */
    public static MensajeCorreo codigoPago(String para, String nombre, String codigo, String concepto, String monto,
                                           long minutosVigencia) {
        String saludo = saludo(nombre);
        String cuerpo = "<h2 style=\"margin:0 0 12px 0;color:#0f172a;font-size:21px\">Autoriza tu pago</h2>"
                + "<p style=\"margin:0 0 12px 0\">" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p style=\"margin:0 0 14px 0\">Estás por confirmar una operación en <strong>Banco Fiera</strong>. "
                + "Verifica que los datos coincidan antes de ingresar tu código:</p>"
                + "<div style=\"" + ESTILO_RESUMEN + "\">"
                + "<div style=\"margin-bottom:8px\"><span style=\"color:#64748b\">Servicio / Concepto:</span><br>"
                + "<strong style=\"color:#0f172a;font-size:15px\">" + HtmlUtils.htmlEscape(concepto) + "</strong></div>"
                + "<div><span style=\"color:#64748b\">Importe a cargar:</span><br>"
                + "<strong style=\"color:#0b6b3a;font-size:18px\">" + HtmlUtils.htmlEscape(monto) + "</strong></div>"
                + "</div>"
                + "<div style=\"" + ESTILO_CAJA_CODIGO + "\">"
                + "<div style=\"font-size:11px;font-weight:700;text-transform:uppercase;letter-spacing:1px;color:#08552e;margin-bottom:6px\">"
                + "Código de autorización</div>"
                + "<p style=\"" + ESTILO_CODIGO + "\">" + HtmlUtils.htmlEscape(codigo) + "</p>"
                + "<div style=\"font-size:12px;color:#047857;margin-top:8px\">Vence en <strong>"
                + minutosVigencia + " minutos</strong> · Válido solo para esta operación</div>"
                + "</div>"
                + "<p style=\"margin:0;color:#b45309;background-color:#fffbeb;border:1px solid #fde68a;"
                + "border-radius:8px;padding:10px 12px;font-size:13px\">"
                + "<strong>¿No reconoces esta operación?</strong> No compartas este código con nadie y cambia tu contraseña inmediatamente.</p>";
        String html = envolver("Código de seguridad para operación", "#a8841a", "Autorización", cuerpo);
        String texto = saludo + "\n\nTu código para autorizar el pago de " + concepto + " por " + monto + " es: " + codigo
                + "\nVence en " + minutosVigencia + " minutos y solo sirve para un pago.";
        return new MensajeCorreo(para, nombre, "Código para autorizar tu pago: " + codigo, html, texto, List.of());
    }

    /** Ticket de un pago exitoso: detalle de la operación, información del producto y el PDF adjunto. */
    public static MensajeCorreo ticketDePago(String para, String nombre, DetalleTicketCorreo d, byte[] pdf) {
        return ticket(para, nombre, false, d, pdf);
    }

    /** Ticket de un pago rechazado: motivo, número de autorización (-1), información del producto y el PDF adjunto. */
    public static MensajeCorreo ticketDeRechazo(String para, String nombre, DetalleTicketCorreo d, byte[] pdf) {
        return ticket(para, nombre, true, d, pdf);
    }

    private static MensajeCorreo ticket(String para, String nombre, boolean rechazada, DetalleTicketCorreo d, byte[] pdf) {
        String saludoTicket = (nombre == null || nombre.isBlank() ? "Hola" : "Hola " + nombre.trim())
                + ", este es el ticket de tu operación.";
        String color = rechazada ? "#b91c1c" : "#047857";
        String fondo = rechazada ? "#fef2f2" : "#ecfdf5";
        String estatus = rechazada ? "Pago rechazado" : "Pago exitoso";
        StringBuilder filas = new StringBuilder();
        filaTicket(filas, "Servicio", d.servicio());
        filaTicket(filas, "Producto", d.producto());
        filaTicket(filas, "Fecha", d.fecha());
        filaTicket(filas, d.etiquetaDestino(), d.destino());
        filaTicket(filas, "Número de autorización", d.numeroAutorizacion());
        filaTicket(filas, "Identificador (UPC)", d.upc());
        filaTicket(filas, "Código de respuesta", d.codigo());
        filaTicket(filas, "Cuenta de cargo", d.cuenta());

        String cuerpo = "<p style=\"margin:0 0 16px 0\">" + HtmlUtils.htmlEscape(saludoTicket) + "</p>"
                + "<div style=\"background-color:" + fondo + ";border-radius:14px;padding:18px;margin:0 0 18px 0;text-align:center\">"
                + "<div style=\"color:" + color + ";font-weight:800;font-size:15px\">" + (rechazada ? "&#10005; " : "&#10003; ")
                + estatus + "</div>"
                + "<div style=\"font-size:30px;font-weight:800;color:#0f172a;margin:4px 0 8px 0\">" + HtmlUtils.htmlEscape(d.monto())
                + "</div>"
                + "<div style=\"font-size:13px;color:#334155\">" + HtmlUtils.htmlEscape(d.explicacion()) + "</div>"
                + "</div>"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"font-size:14px;"
                + "border-collapse:collapse;margin:0 0 18px 0\">" + filas + "</table>"
                + (d.leyenda() == null || d.leyenda().isBlank() ? ""
                        : "<div style=\"background-color:#fbf3dc;border:1px solid #ecd9a4;border-radius:12px;padding:14px 16px;"
                        + "margin:0 0 18px 0;font-size:13px;color:#5b4a14\"><strong style=\"display:block;margin-bottom:4px\">"
                        + "Información del producto</strong>" + HtmlUtils.htmlEscape(d.leyenda().trim()) + "</div>")
                + "<p style=\"margin:0 0 8px 0;font-size:13px;font-weight:700\">Si no reconoces esta operación, cambia tu "
                + "contraseña y contáctanos.</p>"
                + "<p style=\"margin:0;font-size:12px;color:#64748b\">Adjuntamos el comprobante en PDF. Este es un mensaje "
                + "automático de Banco Fiera. No respondas a este correo.</p>";
        String html = envolver("Comprobante de operación", color, rechazada ? "Rechazado" : "Exitoso", cuerpo);

        String texto = saludoTicket + "\n\n" + estatus + "\n" + d.monto() + "\n" + d.explicacion() + "\n\n"
                + "Servicio: " + d.servicio() + "\nProducto: " + d.producto() + "\nFecha: " + d.fecha() + "\n"
                + d.etiquetaDestino() + ": " + d.destino() + "\nNúmero de autorización: " + d.numeroAutorizacion()
                + "\nIdentificador (UPC): " + d.upc() + "\nCódigo de respuesta: " + d.codigo() + "\nCuenta de cargo: " + d.cuenta()
                + (d.leyenda() == null || d.leyenda().isBlank() ? "" : "\n\nInformación del producto\n" + d.leyenda().trim())
                + "\n\nSi no reconoces esta operación, cambia tu contraseña y contáctanos."
                + "\n\nEste es un mensaje automático de Banco Fiera. No respondas a este correo.";
        String asunto = (rechazada ? "Operación rechazada " : "Ticket de tu pago ") + d.upc();
        return new MensajeCorreo(para, nombre, asunto, html, texto,
                List.of(new MensajeCorreo.Adjunto("ticket-" + d.upc() + ".pdf", pdf)));
    }

    private static void filaTicket(StringBuilder filas, String etiqueta, String valor) {
        filas.append("<tr><td style=\"padding:9px 0;border-bottom:1px solid #e2e8f0;color:#64748b\">")
                .append(HtmlUtils.htmlEscape(etiqueta == null ? "" : etiqueta))
                .append("</td><td align=\"right\" style=\"padding:9px 0;border-bottom:1px solid #e2e8f0;font-weight:700\">")
                .append(HtmlUtils.htmlEscape(valor == null || valor.isBlank() ? "—" : valor))
                .append("</td></tr>");
    }

    private static String saludo(String nombre) {
        return nombre == null || nombre.isBlank() ? "Hola:" : "Hola, " + nombre.trim() + ":";
    }
}
