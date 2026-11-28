package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.exception.DosFactoresInvalidoException;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.service.CodigoVerificacionService;
import com.proyecto.servicios.service.DosFactoresService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Nodo «2FA»: autoriza el pago con un segundo factor, como en una app bancaria.
 *
 * <ul>
 *   <li>Con {@code desafioCodigo}: el código que llegó al correo, ligado al cliente, producto y monto (no sirve para
 *   otro cargo). Si no coincide y el cliente tiene app autenticadora, se acepta el código de la app.</li>
 *   <li>Sin {@code desafioCodigo}: solo el código de la app autenticadora.</li>
 * </ul>
 *
 * @author Equipo de Desarrollo
 * @version 2.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DosFactoresHandler implements PasoTransaccionHandler {

    static final String MENSAJE_CODIGO_CORREO_INVALIDO = "El código de verificación es incorrecto, expiró o no corresponde "
            + "a este pago; revisa tu correo o pide uno nuevo";

    private final DosFactoresService dosFactoresService;
    private final CodigoVerificacionService codigoVerificacion;

    @Override
    public void manejar(ContextoTransaccion contexto) {
        TransaccionRequest request = contexto.getRequest();
        Long clienteId = contexto.getClienteId();
        String codigo = request.getCodigo2fa();
        if (request.getDesafioCodigo() == null || request.getDesafioCodigo().isBlank()) {
            dosFactoresService.validarCodigo(clienteId, codigo);
            return;
        }
        if (codigoVerificacion.verificarPago(clienteId, request.getDesafioCodigo(), codigo, request.getIdProducto(),
                request.getMonto())) {
            return;
        }
        if (dosFactoresService.verificarCodigoTotp(clienteId, codigo)) {
            log.info("Pago del cliente {} autorizado con la app autenticadora", clienteId);
            return;
        }
        throw new DosFactoresInvalidoException(MENSAJE_CODIGO_CORREO_INVALIDO);
    }
}
