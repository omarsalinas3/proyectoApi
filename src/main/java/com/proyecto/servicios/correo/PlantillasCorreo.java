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

    /** Comprobante de un pago exitoso con el ticket en PDF adjunto. */
    public static MensajeCorreo ticketDePago(String para, String nombre, String concepto, String monto, String folio,
                                             String upc, String leyenda, byte[] pdf) {
        String saludo = saludo(nombre);
        String cuerpo = "<h2 style=\"margin:0 0 12px 0;color:#047857;font-size:21px\">¡Pago aplicado con éxito!</h2>"
                + "<p style=\"margin:0 0 12px 0\">" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p style=\"margin:0 0 14px 0\">Tu pago de <strong>" + HtmlUtils.htmlEscape(concepto)
                + "</strong> por <strong>" + HtmlUtils.htmlEscape(monto) + "</strong> se procesó correctamente.</p>"
                + "<div style=\"" + ESTILO_RESUMEN + "\">"
                + "<div style=\"margin-bottom:8px\"><span style=\"color:#64748b\">Concepto:</span> "
                + "<strong>" + HtmlUtils.htmlEscape(concepto) + "</strong></div>"
                + "<div style=\"margin-bottom:8px\"><span style=\"color:#64748b\">Monto pagado:</span> "
                + "<strong style=\"color:#047857\">" + HtmlUtils.htmlEscape(monto) + "</strong></div>"
                + "<div style=\"margin-bottom:8px\"><span style=\"color:#64748b\">Folio de autorización:</span> "
                + "<strong>" + HtmlUtils.htmlEscape(folio) + "</strong></div>"
                + "<div><span style=\"color:#64748b\">Folio de operación (UPC):</span> "
                + "<code>" + HtmlUtils.htmlEscape(upc) + "</code></div>"
                + "</div>"
                + bloqueLeyenda(leyenda)
                + "<p style=\"margin:0;font-size:14px;color:#334155\">Adjuntamos tu comprobante oficial en formato "
                + "<strong>PDF</strong>. También puedes consultarlo y descargarlo en cualquier momento desde la sección "
                + "<em>Historial</em> de la app.</p>";
        String html = envolver("Comprobante de operación aplicada", "#047857", "Pago exitoso", cuerpo);
        String texto = saludo + "\n\nTu pago de " + concepto + " por " + monto + " se aplicó correctamente.\nFolio: "
                + folio + "\nOperación: " + upc + textoLeyenda(leyenda) + "\nAdjuntamos tu ticket en PDF.";
        return new MensajeCorreo(para, nombre, "Ticket de tu pago " + upc, html, texto,
                List.of(new MensajeCorreo.Adjunto("ticket-" + upc + ".pdf", pdf)));
    }

    /** Comprobante de un pago rechazado por el proveedor, con el motivo y el ticket en PDF adjunto. */
    public static MensajeCorreo ticketDeRechazo(String para, String nombre, String concepto, String monto, String codigo,
                                                String motivo, String upc, String leyenda, byte[] pdf) {
        String saludo = saludo(nombre);
        String cuerpo = "<h2 style=\"margin:0 0 12px 0;color:#b91c1c;font-size:21px\">Operación rechazada</h2>"
                + "<p style=\"margin:0 0 12px 0\">" + HtmlUtils.htmlEscape(saludo) + "</p>"
                + "<p style=\"margin:0 0 14px 0\">Tu intento de pago de <strong>" + HtmlUtils.htmlEscape(concepto)
                + "</strong> por <strong>" + HtmlUtils.htmlEscape(monto)
                + "</strong> fue rechazado por el proveedor del servicio. <strong>No se realizó ningún cargo</strong> "
                + "a tu cuenta de Banco Fiera.</p>"
                + "<div style=\"background-color:#fef2f2;border:1px solid #fecaca;border-radius:12px;padding:16px 18px;margin:20px 0;font-size:14px\">"
                + "<div style=\"margin-bottom:6px\"><span style=\"color:#7f1d1d\">Folio de operación (UPC):</span> "
                + "<strong>" + HtmlUtils.htmlEscape(upc) + "</strong></div>"
                + "<div><span style=\"color:#7f1d1d\">Código de respuesta del proveedor:</span> "
                + "<strong>" + HtmlUtils.htmlEscape(codigo) + "</strong></div>"
                + (motivo == null || motivo.isBlank() ? "" : "<div style=\"margin-top:6px\"><span style=\"color:#7f1d1d\">Motivo:</span> "
                        + "<strong>" + HtmlUtils.htmlEscape(motivo) + "</strong></div>")
                + "</div>"
                + bloqueLeyenda(leyenda)
                + "<p style=\"margin:0;font-size:14px;color:#334155\">Adjuntamos el comprobante en PDF con el detalle "
                + "del rechazo y los datos de contacto para aclaraciones.</p>";
        String html = envolver("Aviso de operación no aplicada", "#b91c1c", "Rechazada", cuerpo);
        String texto = saludo + "\n\nTu pago de " + concepto + " por " + monto + " fue rechazado y no se hizo ningún cargo."
                + "\nOperación: " + upc + "\nCódigo de respuesta: " + codigo
                + (motivo == null || motivo.isBlank() ? "" : "\nMotivo: " + motivo) + textoLeyenda(leyenda)
                + "\nAdjuntamos el comprobante en PDF.";
        return new MensajeCorreo(para, nombre, "Operación rechazada " + upc, html, texto,
                List.of(new MensajeCorreo.Adjunto("ticket-" + upc + ".pdf", pdf)));
    }

    /** Recuadro con la leyenda del producto (indicaciones y condiciones del servicio), si la tiene. */
    private static String bloqueLeyenda(String leyenda) {
        if (leyenda == null || leyenda.isBlank()) {
            return "";
        }
        return "<div style=\"background-color:#fbf3dc;border:1px solid #ecd9a4;border-radius:12px;padding:14px 16px;"
                + "margin:0 0 18px 0;font-size:13px;color:#5b4a14\"><strong style=\"display:block;margin-bottom:4px\">"
                + "Leyenda del producto</strong>" + HtmlUtils.htmlEscape(leyenda.trim()) + "</div>";
    }

    private static String textoLeyenda(String leyenda) {
        return leyenda == null || leyenda.isBlank() ? "" : "\n\nLeyenda del producto: " + leyenda.trim();
    }

    private static String saludo(String nombre) {
        return nombre == null || nombre.isBlank() ? "Hola:" : "Hola, " + nombre.trim() + ":";
    }
}
