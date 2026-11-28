package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.LoginEntity;

import java.math.BigDecimal;

/**
 * Códigos de 6 dígitos enviados al correo del cliente, como en una app bancaria:
 * <ul>
 *   <li>{@link #PROPOSITO_REGISTRO}: confirma que el correo registrado es del cliente. Sin correo confirmado no se
 *   entrega token.</li>
 *   <li>{@link #PROPOSITO_PAGO}: autoriza un cargo; el código queda ligado al producto y al monto.</li>
 * </ul>
 *
 * @author Equipo de Desarrollo
 * @version 2.0
 */
public interface CodigoVerificacionService {

    String PROPOSITO_REGISTRO = "REGISTRO";
    String PROPOSITO_PAGO = "PAGO";
    String METODO_CORREO = "CORREO";

    /** Envía el código para confirmar el correo del cliente (al registrarse o al iniciar sesión sin confirmarlo). */
    Desafio iniciarVerificacionCorreo(LoginEntity login, String usuarioLogin);

    /**
     * Valida el código de confirmación del correo y lo marca como usado.
     *
     * @return las credenciales del cliente y el identificador con el que se registró o inició sesión.
     * @throws com.proyecto.servicios.exception.CredencialesInvalidasException si el código no es válido.
     */
    Verificado verificarCorreo(String desafioId, String codigo);

    /** Envía otro código de confirmación del correo (respetando la espera entre envíos). */
    Desafio reenviarVerificacionCorreo(String desafioId);

    /**
     * Envía el código para autorizar el pago de {@code concepto} por {@code monto}. Si ya hay uno vigente para el
     * mismo producto y monto, lo reutiliza sin enviar otro correo.
     */
    Desafio iniciarPago(Long clienteId, Long idProducto, BigDecimal monto, String concepto);

    /** Envía otro código para el mismo pago (solo el dueño del pago). */
    Desafio reenviarPago(Long clienteId, String desafioId);

    /**
     * Valida y consume el código de un pago. Un código incorrecto cuenta como intento fallido.
     *
     * @return {@code true} si el código es del cliente, del mismo producto y monto, está vigente y es correcto.
     */
    boolean verificarPago(Long clienteId, String desafioId, String codigo, Long idProducto, BigDecimal monto);

    /**
     * Código pendiente.
     *
     * @param id                identificador que la app envía con el código.
     * @param destino           correo enmascarado al que se envió.
     * @param expiraEnSegundos  vigencia restante del código.
     * @param reenvioEnSegundos segundos que faltan para poder pedir otro.
     */
    record Desafio(String id, String destino, long expiraEnSegundos, long reenvioEnSegundos) {
    }

    /** Resultado de un código de confirmación de correo válido. */
    record Verificado(LoginEntity login, String usuarioLogin) {
    }
}
