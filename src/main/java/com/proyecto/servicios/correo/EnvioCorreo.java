package com.proyecto.servicios.correo;

/**
 * Envío de correos transaccionales (códigos de verificación y tickets de pago).
 *
 * <p>Render gratis bloquea los puertos SMTP (25, 465 y 587), por eso en producción se envía con la API HTTP de
 * Brevo ({@code correo.proveedor=brevo}); en local, sin credenciales, se usa {@link RegistroEnvioCorreo}.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public interface EnvioCorreo {

    /**
     * Envía el correo.
     *
     * @throws CorreoNoEnviadoException si el proveedor no lo aceptó.
     */
    void enviar(MensajeCorreo mensaje);
}
