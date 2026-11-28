package com.proyecto.servicios.handler.transaccion;

/**
 * Se publica cuando una transacción queda EXITOSA o RECHAZADA (en el envío o al confirmarla después): en ambos casos
 * se envía el comprobante al correo del cliente.
 *
 * @param transaccionId id de la transacción.
 */
public record PagoFinalizadoEvent(Long transaccionId) {
}
