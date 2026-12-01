package com.proyecto.servicios.service;

import com.proyecto.servicios.correo.DetalleTicketCorreo;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.security.UsuarioAutenticado;

/**
 * Ticket (comprobante) en PDF de un pago exitoso.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public interface TicketService {

    /**
     * Detalle de un pago EXITOSO del cliente autenticado.
     *
     * @throws com.proyecto.servicios.exception.TransaccionNoEncontradaException si no existe o es de otro cliente.
     * @throws com.proyecto.servicios.exception.ValidacionNegocioException si el pago no quedó exitoso.
     */
    TransaccionHistorialResponse operacionConTicket(String upc, UsuarioAutenticado usuario);

    /** PDF del ticket del pago del cliente autenticado. */
    byte[] generar(String upc, UsuarioAutenticado usuario);

    /** Arma el PDF con el detalle del pago y el nombre del titular. */
    byte[] pdf(TransaccionHistorialResponse pago, String titular);

    /** Datos del ticket ya formateados para el correo (los mismos que el PDF). */
    DetalleTicketCorreo detalleCorreo(TransaccionHistorialResponse pago);
}
