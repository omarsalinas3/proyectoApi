package com.proyecto.servicios.service;

import com.proyecto.servicios.model.referencia.request.VerificarReferenciaRequest;
import com.proyecto.servicios.model.referencia.response.VerificacionReferenciaResponse;
import com.proyecto.servicios.security.UsuarioAutenticado;

/**
 * Validación de referencias de pago de servicios.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public interface ReferenciaService {

    /**
     * Valida el formato de la referencia y, si el servicio ofrece consulta en línea, la verifica con GestoPago.
     *
     * @return verificación válida con su folio; si no es válida se lanza {@code ReferenciaInvalidaException}.
     */
    VerificacionReferenciaResponse verificar(VerificarReferenciaRequest request, UsuarioAutenticado usuario);
}
