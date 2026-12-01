package com.proyecto.servicios.service.Impl;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.proyecto.servicios.correo.DetalleTicketCorreo;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.TicketService;
import com.proyecto.servicios.service.TransaccionService;
import com.proyecto.servicios.util.FormatoTicket;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Ticket en PDF (OpenPDF) con los datos del comprobante: operación, folio de autorización, servicio, referencia o
 * teléfono, monto, fecha y titular. En modo simulado lo indica para que no se confunda con un pago real.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Service
public class TicketServiceImpl implements TicketService {

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final Color COLOR_PRIMARIO = new Color(11, 107, 58);
    private static final Color COLOR_TENUE = new Color(100, 116, 139);
    private static final String SIN_DATO = FormatoTicket.SIN_DATO;

    private final TransaccionService transaccionService;
    private final UsuarioRepository usuarioRepository;
    private static final Color COLOR_RECHAZO = new Color(185, 28, 28);

    private final ZoneId zona;
    private final boolean simulado;
    private final String telefonoAclaraciones;
    private final String horarioAclaraciones;

    public TicketServiceImpl(TransaccionService transaccionService,
                             UsuarioRepository usuarioRepository,
                             @Value("${app.zona-horaria:America/Mexico_City}") String zona,
                             @Value("${gestopago.modo:real}") String modo,
                             @Value("${ticket.aclaraciones.telefono:800 000 0000}") String telefonoAclaraciones,
                             @Value("${ticket.aclaraciones.horario:lunes a domingo de 8 a 22 h}") String horarioAclaraciones) {
        this.transaccionService = transaccionService;
        this.usuarioRepository = usuarioRepository;
        this.zona = ZoneId.of(zona);
        this.simulado = "simulado".equalsIgnoreCase(modo);
        this.telefonoAclaraciones = telefonoAclaraciones;
        this.horarioAclaraciones = horarioAclaraciones;
    }

    /** Ej. «Recarga Telcel - Telcel $50». */
    private static String concepto(TransaccionHistorialResponse pago) {
        String producto = pago.getProducto();
        String servicio = pago.getServicio();
        if (producto == null || producto.isBlank()) {
            return servicio == null || servicio.isBlank() ? "Operación " + pago.getUpc() : servicio;
        }
        return servicio == null || servicio.isBlank() || producto.toLowerCase().contains(servicio.toLowerCase())
                ? producto : servicio + " - " + producto;
    }

    @Override
    @Transactional(readOnly = true)
    public TransaccionHistorialResponse operacionConTicket(String upc, UsuarioAutenticado usuario) {
        TransaccionHistorialResponse pago = transaccionService.detalle(upc, usuario);
        if (pago.getEstatus() != EstatusTransaccionEnum.EXITOSA && pago.getEstatus() != EstatusTransaccionEnum.RECHAZADA) {
            throw new ValidacionNegocioException(String.format(
                    "La operación %s está %s; el ticket se genera cuando se aplica o se rechaza", upc, pago.getEstatus()));
        }
        return pago;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] generar(String upc, UsuarioAutenticado usuario) {
        TransaccionHistorialResponse pago = operacionConTicket(upc, usuario);
        String titular = usuarioRepository.findById(usuario.clienteId()).map(FormatoTicket::nombreCompleto).orElse(null);
        return pdf(pago, titular);
    }

    @Override
    public byte[] pdf(TransaccionHistorialResponse pago, String titular) {
        boolean rechazada = pago.getEstatus() == EstatusTransaccionEnum.RECHAZADA;
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        Document documento = new Document(new Rectangle(300, 640), 24, 24, 28, 24);
        try {
            PdfWriter.getInstance(documento, salida);
            documento.addTitle("Ticket " + pago.getUpc());
            documento.addCreator("Banco Fiera");
            documento.open();

            documento.add(centrado("Banco Fiera", new Font(Font.HELVETICA, 16, Font.BOLD, COLOR_PRIMARIO)));
            documento.add(centrado("Comprobante de operación", new Font(Font.HELVETICA, 10, Font.NORMAL, COLOR_TENUE)));
            if (simulado) {
                documento.add(centrado("OPERACIÓN SIMULADA — SIN VALIDEZ FISCAL NI COMERCIAL",
                        new Font(Font.HELVETICA, 8, Font.BOLD, new Color(180, 83, 9))));
            }
            documento.add(new Paragraph(" "));
            documento.add(rechazada
                    ? centrado("PAGO RECHAZADO", new Font(Font.HELVETICA, 10, Font.BOLD, COLOR_RECHAZO))
                    : centrado("PAGO EXITOSO", new Font(Font.HELVETICA, 10, Font.BOLD, new Color(21, 128, 61))));
            documento.add(centrado(FormatoTicket.moneda(pago.getMonto()), new Font(Font.HELVETICA, 22, Font.BOLD)));
            documento.add(centrado(concepto(pago), new Font(Font.HELVETICA, 10, Font.BOLD, COLOR_TENUE)));
            Paragraph explicacion = new Paragraph(new Chunk(explicacion(pago),
                    new Font(Font.HELVETICA, 8, Font.NORMAL, rechazada ? COLOR_RECHAZO : COLOR_TENUE)));
            explicacion.setAlignment(Element.ALIGN_CENTER);
            explicacion.setSpacingBefore(6);
            documento.add(explicacion);
            documento.add(new Paragraph(" "));

            PdfPTable tabla = new PdfPTable(new float[]{42, 58});
            tabla.setWidthPercentage(100);
            fila(tabla, "Servicio", texto(pago.getServicio()));
            fila(tabla, "Producto", texto(pago.getProducto()));
            fila(tabla, "Fecha", fecha(pago.getFechaActualizacion() != null ? pago.getFechaActualizacion() : pago.getFecha()));
            if (pago.getReferencia() != null) {
                fila(tabla, "Referencia", pago.getReferencia());
            } else {
                fila(tabla, "Teléfono", texto(pago.getTelefono()));
            }
            fila(tabla, "Número de autorización", numeroAutorizacion(pago));
            fila(tabla, "Identificador (UPC)", pago.getUpc());
            fila(tabla, "Código de respuesta", codigoGp(pago.getCodigoProveedor()));
            if (!rechazada) {
                fila(tabla, "Comisión", FormatoTicket.moneda(pago.getComision() != null ? pago.getComision() : BigDecimal.ZERO));
                fila(tabla, "ID de transacción", pago.getIdTransaccionProveedor() != null
                        ? String.valueOf(pago.getIdTransaccionProveedor()) : SIN_DATO);
            }
            fila(tabla, "Cuenta de cargo", FormatoTicket.cuentaEnmascarada(pago.getNumCuenta()));
            fila(tabla, "Titular", texto(titular));
            documento.add(tabla);

            if (pago.getLeyenda() != null && !pago.getLeyenda().isBlank()) {
                Paragraph titulo = new Paragraph(new Chunk("Información del producto",
                        new Font(Font.HELVETICA, 9, Font.BOLD, COLOR_PRIMARIO)));
                titulo.setSpacingBefore(12);
                documento.add(titulo);
                Paragraph texto = new Paragraph(new Chunk(pago.getLeyenda().trim(), new Font(Font.HELVETICA, 8, Font.NORMAL)));
                texto.setAlignment(Element.ALIGN_JUSTIFIED);
                documento.add(texto);
            }

            Font pie = new Font(Font.HELVETICA, 7, Font.ITALIC, COLOR_TENUE);
            Paragraph seguridad = new Paragraph(new Chunk("Si no reconoces esta operación, cambia tu contraseña y contáctanos.",
                    new Font(Font.HELVETICA, 8, Font.BOLD)));
            seguridad.setSpacingBefore(12);
            seguridad.setAlignment(Element.ALIGN_CENTER);
            documento.add(seguridad);
            documento.add(centrado("Aclaraciones Banco Fiera: " + telefonoAclaraciones + " (" + horarioAclaraciones
                    + "). Ten a la mano el identificador (UPC), la fecha y el código de respuesta.", pie));
        } catch (DocumentException e) {
            throw new IllegalStateException("No fue posible generar el ticket del pago " + pago.getUpc(), e);
        } finally {
            if (documento.isOpen()) {
                documento.close();
            }
        }
        return salida.toByteArray();
    }

    @Override
    public DetalleTicketCorreo detalleCorreo(TransaccionHistorialResponse pago) {
        boolean servicio = pago.getReferencia() != null;
        return new DetalleTicketCorreo(texto(pago.getServicio()), texto(pago.getProducto()), FormatoTicket.moneda(pago.getMonto()),
                fecha(pago.getFechaActualizacion() != null ? pago.getFechaActualizacion() : pago.getFecha()),
                servicio ? "Referencia" : "Teléfono", texto(servicio ? pago.getReferencia() : pago.getTelefono()),
                numeroAutorizacion(pago), pago.getUpc(), codigoGp(pago.getCodigoProveedor()),
                FormatoTicket.cuentaEnmascarada(pago.getNumCuenta()), explicacion(pago), pago.getLeyenda());
    }

    /** Explicación para el cliente bajo el importe (en un rechazo: el motivo, el código y que no hubo cargo). */
    public static String explicacion(TransaccionHistorialResponse pago) {
        if (pago.getEstatus() != EstatusTransaccionEnum.RECHAZADA) {
            return "El pago se aplicó correctamente y se cargó a tu cuenta. Conserva este comprobante.";
        }
        String motivo = pago.getMensajeProveedor() == null || pago.getMensajeProveedor().isBlank()
                ? "" : " Motivo: " + pago.getMensajeProveedor().trim().replaceAll("[.\\s]+$", "") + ".";
        return "GestoPago, el proveedor del servicio, rechazó la operación." + motivo
                + " Verifica el teléfono, la referencia o el monto e intenta de nuevo más tarde. No se realizó ningún cargo; "
                + "el importe se devolvió a tu cuenta. (Código " + codigoGp(pago.getCodigoProveedor()) + ")";
    }

    /** En un rechazo GestoPago responde -1 (no autorizada); si no llegó el dato se muestra igual. */
    public static String numeroAutorizacion(TransaccionHistorialResponse pago) {
        String folio = pago.getFolio();
        if (folio != null && !folio.isBlank()) {
            return folio;
        }
        return pago.getEstatus() == EstatusTransaccionEnum.RECHAZADA ? "-1" : SIN_DATO;
    }

    /** Código de respuesta de GestoPago con prefijo, ej. «GP-55». */
    public static String codigoGp(String codigo) {
        return codigo == null || codigo.isBlank() ? SIN_DATO : "GP-" + codigo.trim();
    }

    private static Paragraph centrado(String texto, Font fuente) {
        Paragraph p = new Paragraph(new Chunk(texto, fuente));
        p.setAlignment(Element.ALIGN_CENTER);
        return p;
    }

    private static void fila(PdfPTable tabla, String etiqueta, String valor) {
        tabla.addCell(celda(etiqueta, new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_TENUE)));
        PdfPCell celdaValor = celda(valor, new Font(Font.HELVETICA, 9, Font.BOLD));
        celdaValor.setHorizontalAlignment(Element.ALIGN_RIGHT);
        tabla.addCell(celdaValor);
    }

    private static PdfPCell celda(String texto, Font fuente) {
        PdfPCell celda = new PdfPCell(new Phrase(texto, fuente));
        celda.setBorder(Rectangle.BOTTOM);
        celda.setBorderColor(new Color(226, 232, 240));
        celda.setPaddingTop(5);
        celda.setPaddingBottom(5);
        return celda;
    }

    private String fecha(OffsetDateTime fecha) {
        return fecha == null ? SIN_DATO : fecha.atZoneSameInstant(zona).format(FORMATO_FECHA);
    }

    private static String texto(String valor) {
        return valor == null || valor.isBlank() ? SIN_DATO : valor;
    }
}
