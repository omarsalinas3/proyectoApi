package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import com.proyecto.servicios.enums.TipoOperacionEnum;
import com.proyecto.servicios.exception.ReferenciaNoVerificadaException;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.repositorys.transaccion.VerificacionReferenciaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Nodo «Referencia validada»: un pago de servicio solo continúa con el folio de una verificación válida del mismo
 * cliente, servicio y referencia, y todavía vigente ({@code POST /api/v1/referencias/verificar}). Las recargas no
 * llevan referencia y no pasan por aquí.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Component
@RequiredArgsConstructor
public class ReferenciaVerificadaHandler implements PasoTransaccionHandler {

    private final VerificacionReferenciaRepository verificacionRepository;
    private final Clock clock;

    @Override
    public void manejar(ContextoTransaccion contexto) {
        if (TipoOperacionEnum.desde(contexto.getProducto().getTipoFront()) != TipoOperacionEnum.PAGO_SERVICIO) {
            return;
        }
        TransaccionRequest request = contexto.getRequest();
        if (request.getFolioVerificacion() == null || request.getFolioVerificacion().isBlank()) {
            throw new ReferenciaNoVerificadaException("Antes de pagar valide la referencia con POST /api/v1/referencias/verificar "
                    + "y envíe el folioVerificacion que devuelve");
        }
        VerificacionReferenciaEntity verificacion = verificacionRepository
                .findByFolioAndUsuarioId(request.getFolioVerificacion(), contexto.getUsuario().clienteId())
                .orElseThrow(() -> new ReferenciaNoVerificadaException("El folio de verificación no existe; valide la referencia de nuevo"));

        if (!verificacion.isValida()) {
            throw new ReferenciaNoVerificadaException("La referencia de ese folio no fue válida; no se puede pagar");
        }
        if (!verificacion.getIdServicio().equals(contexto.getProducto().getIdServicio())
                || !verificacion.getReferencia().equals(request.getReferencia())) {
            throw new ReferenciaNoVerificadaException("El folio de verificación corresponde a otro servicio u otra referencia; "
                    + "valide la referencia que va a pagar");
        }
        if (verificacion.getExpiraEn().isBefore(OffsetDateTime.now(clock))) {
            throw new ReferenciaNoVerificadaException("La verificación de la referencia venció; valídela de nuevo para pagar");
        }
    }
}
