package com.proyecto.servicios.service;

import com.proyecto.servicios.model.common.PaginaResponse;
import com.proyecto.servicios.model.transaccion.request.HistorialTransaccionesRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.CodigoPagoResponse;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.security.UsuarioAutenticado;

import java.math.BigDecimal;

/**
 * Transacciones de pago/venta con GestoPago.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public interface TransaccionService {

    /**
     * Ejecuta el flujo completo de sendTx (validaciones, cifrado, token, envío y registro).
     */
    TransaccionResponse enviar(TransaccionRequest request, UsuarioAutenticado usuario);

    /**
     * Consulta con confirmTx el resultado de una transacción que quedó pendiente por timeout.
     */
    TransaccionResponse confirmar(String upc, UsuarioAutenticado usuario);

    /**
     * Pagos del cliente autenticado, del más reciente al más antiguo.
     */
    PaginaResponse<TransaccionHistorialResponse> historial(HistorialTransaccionesRequest request, UsuarioAutenticado usuario);

    /**
     * Detalle de un pago del cliente autenticado.
     */
    TransaccionHistorialResponse detalle(String upc, UsuarioAutenticado usuario);

    /**
     * Envía al correo del cliente el código que autoriza pagar {@code monto} del producto {@code idProducto}.
     */
    CodigoPagoResponse solicitarCodigo(Long idProducto, BigDecimal monto, UsuarioAutenticado usuario);

    /**
     * Envía otro código para el mismo pago.
     */
    CodigoPagoResponse reenviarCodigo(String desafioId, UsuarioAutenticado usuario);
}
