package com.proyecto.servicios.service;

import com.proyecto.servicios.model.cliente.response.DosFactoresResponse;
import com.proyecto.servicios.security.UsuarioAutenticado;

/**
 * Segundo factor de autenticación (TOTP) de los clientes.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public interface DosFactoresService {

    /**
     * Genera un secreto nuevo (aún inactivo) y devuelve los datos para darlo de alta en la app de autenticación.
     *
     * @throws com.proyecto.servicios.exception.ValidacionNegocioException si el 2FA ya está activo.
     */
    DosFactoresResponse iniciarActivacion(UsuarioAutenticado usuario);

    /**
     * Activa el 2FA tras comprobar un código generado con el secreto recién entregado.
     *
     * @throws com.proyecto.servicios.exception.DosFactoresInvalidoException si el código no es válido.
     */
    DosFactoresResponse confirmarActivacion(UsuarioAutenticado usuario, String codigo);

    /**
     * Verifica (y consume) el código de la app autenticadora en un pago que no trae código de correo.
     *
     * @throws com.proyecto.servicios.exception.DosFactoresNoConfiguradoException si el cliente no tiene app autenticadora
     *         (debe autorizar el pago con el código enviado al correo).
     * @throws com.proyecto.servicios.exception.DosFactoresInvalidoException si el código falta, no es válido o ya se usó.
     */
    void validarCodigo(Long clienteId, String codigo);

    /**
     * Verifica (y consume) un código de la app autenticadora sin lanzar excepción; en un pago se acepta como
     * alternativa al código enviado por correo.
     *
     * @return {@code true} si el cliente tiene la app autenticadora activa y el código es válido.
     */
    boolean verificarCodigoTotp(Long clienteId, String codigo);

    /** Indica si el cliente tiene activa la app autenticadora. */
    boolean estaActivo(Long clienteId);
}
