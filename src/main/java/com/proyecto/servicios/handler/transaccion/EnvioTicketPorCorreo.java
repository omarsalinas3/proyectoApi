package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.correo.EnvioCorreo;
import com.proyecto.servicios.correo.PlantillasCorreo;
import com.proyecto.servicios.correo.RegistroEnvioCorreo;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.entity.transaccion.TransaccionEntity;
import com.proyecto.servicios.enums.EstatusTransaccionEnum;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.TicketService;
import com.proyecto.servicios.util.FormatoTicket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envía el ticket al correo del cliente cuando la transacción queda EXITOSA o RECHAZADA (con el motivo del rechazo).
 *
 * <p>Corre después del commit y en segundo plano: un fallo del correo nunca afecta el pago (que ya quedó aplicado)
 * y el cliente puede descargar el ticket desde el historial.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EnvioTicketPorCorreo {

    private final TransaccionRepository transaccionRepository;
    private final TicketService ticketService;
    private final EnvioCorreo envioCorreo;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void alFinalizarPago(PagoFinalizadoEvent evento) {
        try {
            enviar(evento.transaccionId());
        } catch (RuntimeException e) {
            log.error("No se pudo enviar el ticket de la transacción {} por correo: {}", evento.transaccionId(), e.getMessage());
        }
    }

    void enviar(Long transaccionId) {
        TransaccionEntity tx = transaccionRepository.findById(transaccionId).orElse(null);
        if (tx == null || tx.getUsuario() == null) {
            log.warn("Ticket no enviado: la transacción {} no existe o no tiene cliente", transaccionId);
            return;
        }
        UsuarioEntity usuario = tx.getUsuario();
        if (usuario.getCorreo() == null || usuario.getCorreo().isBlank()) {
            log.info("Ticket de {} no enviado: el cliente {} no tiene correo", tx.getUpc(), usuario.getId());
            return;
        }
        UsuarioAutenticado titular = new UsuarioAutenticado(usuario.getId(), usuario.getCorreo(), RolEnum.CLIENTE);
        TransaccionHistorialResponse pago = ticketService.operacionConTicket(tx.getUpc(), titular);
        byte[] pdf = ticketService.pdf(pago, FormatoTicket.nombreCompleto(usuario));
        String concepto = pago.getServicio() != null ? pago.getServicio() : "tu servicio";
        if (pago.getEstatus() == EstatusTransaccionEnum.RECHAZADA) {
            String codigo = pago.getCodigoProveedor() != null ? pago.getCodigoProveedor() : FormatoTicket.SIN_DATO;
            envioCorreo.enviar(PlantillasCorreo.ticketDeRechazo(usuario.getCorreo(), usuario.getNombre(), concepto,
                    FormatoTicket.moneda(pago.getMonto()), codigo, pago.getMensajeProveedor(), pago.getUpc(), pago.getLeyenda(), pdf));
        } else {
            String folio = pago.getFolio() != null ? pago.getFolio() : FormatoTicket.SIN_DATO;
            envioCorreo.enviar(PlantillasCorreo.ticketDePago(usuario.getCorreo(), usuario.getNombre(), concepto,
                    FormatoTicket.moneda(pago.getMonto()), folio, pago.getUpc(), pago.getLeyenda(), pdf));
        }
        log.info("Ticket de {} enviado a {}", tx.getUpc(), RegistroEnvioCorreo.enmascarar(usuario.getCorreo()));
    }
}
