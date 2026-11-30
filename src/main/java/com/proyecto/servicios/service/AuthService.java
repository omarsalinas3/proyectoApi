package com.proyecto.servicios.service;

import com.proyecto.servicios.model.cliente.request.LoginRequest;
import com.proyecto.servicios.model.cliente.response.LoginResponse;
import com.proyecto.servicios.security.UsuarioAutenticado;

/**
 * Interfaz de servicio para la gestión de autenticación, control de sesiones dinámicas
 * y cierre de sesión de clientes.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public interface AuthService {

    /**
     * Autentica a un usuario verificando credenciales cifradas y activa su sesión.
     *
     * @param request datos de inicio de sesión con usuario, contraseña y timeout dinámico opcional.
     * @return respuesta con el estado de la sesión activa y metadatos.
     */
    LoginResponse login(LoginRequest request);

    /**
     * Valida el estado de la sesión activa y evalúa si ha superado el tiempo de inactividad permitido.
     * Si supera el límite, la sesión pasa automáticamente a inactiva (false).
     *
     * @param username identificador del usuario.
     * @param tiempoInactividadSegundos timeout dinámico en segundos para esta consulta (opcional).
     * @return estado actual de la sesión si sigue activa.
     */
    LoginResponse verificarEstadoSesion(String username, Integer tiempoInactividadSegundos);

    /**
     * Cierra formalmente la sesión de un usuario, desactivando su bandera de sesión activa.
     *
     * @param username identificador del usuario.
     * @return estado de confirmación de cierre de sesión.
     */
    LoginResponse logout(String username);

    /**
     * Verifica la sesión del usuario dueño del token (no permite consultar sesiones de terceros).
     *
     * @param usuario identidad extraída del token JWT.
     * @param tiempoInactividadSegundos timeout dinámico en segundos para esta consulta (opcional).
     * @return estado actual de la sesión si sigue activa.
     */
    LoginResponse verificarEstadoSesion(UsuarioAutenticado usuario, Integer tiempoInactividadSegundos);

    /**
     * Cierra la sesión del usuario dueño del token; el token deja de ser aceptado por la API.
     *
     * @param usuario identidad extraída del token JWT.
     * @return estado de confirmación de cierre de sesión.
     */
    LoginResponse logout(UsuarioAutenticado usuario);

    /**
     * Valida, en cada petición autenticada de un cliente, que su sesión siga activa, que no haya expirado por
     * inactividad, que el cliente no esté dado de baja y que el token sea el de su sesión vigente (sesión única: si
     * inició sesión en otro dispositivo, el token anterior se rechaza). Si es válida, renueva la última actividad.
     *
     * @param clienteId identificador del cliente contenido en el token.
     * @param sesionId  identificador de sesión ({@code jti}) del token.
     * @throws com.proyecto.servicios.exception.SesionExpiradaException si la sesión ya no es válida.
     */
    void validarSesionToken(Long clienteId, String sesionId);

    /**
     * Sesión única del ejecutivo: solo el token de su último inicio de sesión es válido.
     *
     * @throws com.proyecto.servicios.exception.SesionExpiradaException si el token es de una sesión anterior.
     */
    void validarSesionEjecutivo(String sesionId);

    /**
     * Envía el código para confirmar el correo de un cliente recién registrado.
     *
     * @return el código pendiente (requiereCodigo = true, sin token), o {@code null} si la confirmación está desactivada.
     */
    LoginResponse iniciarVerificacionRegistro(String username);

    /**
     * Confirma el correo con el código recibido y entrega el token (la sesión queda iniciada).
     */
    LoginResponse verificarCorreo(String desafioId, String codigo);

    /**
     * Envía otro código de confirmación del correo.
     */
    LoginResponse reenviarCodigoCorreo(String desafioId);
}
