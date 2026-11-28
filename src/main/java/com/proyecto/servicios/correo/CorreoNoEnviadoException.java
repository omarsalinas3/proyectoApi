package com.proyecto.servicios.correo;

/**
 * El proveedor de correo no aceptó el mensaje (credenciales, remitente no verificado, límite diario o red).
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public class CorreoNoEnviadoException extends RuntimeException {

    public CorreoNoEnviadoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
