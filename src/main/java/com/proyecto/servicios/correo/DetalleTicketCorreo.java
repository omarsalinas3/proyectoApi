package com.proyecto.servicios.correo;

/**
 * Datos del ticket que se muestran en el correo, ya formateados (mismos que el PDF adjunto).
 *
 * @param servicio            nombre del servicio (ej. Telcel)
 * @param producto            producto pagado (ej. Telcel $50)
 * @param monto               importe con formato de moneda
 * @param fecha               fecha y hora de la operación
 * @param etiquetaDestino     «Teléfono» en recargas o «Referencia» en pagos de servicio
 * @param destino             número o referencia pagada
 * @param numeroAutorizacion  folio de GestoPago (en un rechazo, -1)
 * @param upc                 identificador de la operación
 * @param codigo              código de respuesta con prefijo (ej. «Código GP-55»)
 * @param cuenta              cuenta de cargo enmascarada
 * @param explicacion         texto para el cliente bajo el importe (motivo y efecto en su cuenta)
 * @param leyenda             leyenda del producto (aclaraciones del proveedor); puede ser null
 */
public record DetalleTicketCorreo(String servicio, String producto, String monto, String fecha, String etiquetaDestino,
                                  String destino, String numeroAutorizacion, String upc, String codigo, String cuenta,
                                  String explicacion, String leyenda) {
}
