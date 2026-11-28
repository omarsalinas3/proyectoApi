package com.proyecto.servicios.correo;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Modo de desarrollo local ({@code correo.proveedor=registro}, el valor por defecto): no envía nada y escribe el
 * correo en el log para poder probar el inicio de sesión en dos pasos sin un proveedor.
 *
 * <p>Como el texto incluye el código de verificación, en Render debe configurarse {@code CORREO_PROVEEDOR=brevo}.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "correo.proveedor", havingValue = "registro", matchIfMissing = true)
public class RegistroEnvioCorreo implements EnvioCorreo {

    public RegistroEnvioCorreo() {
        log.warn("Correo en MODO REGISTRO: los mensajes (incluidos los códigos de verificación) solo se escriben en el log. "
                + "Configure CORREO_PROVEEDOR=brevo para enviarlos de verdad");
    }

    @Override
    public void enviar(MensajeCorreo mensaje) {
        log.warn("[CORREO NO ENVIADO - modo registro] Para: {} | Asunto: {} | Adjuntos: {}\n{}",
                enmascarar(mensaje.para()), mensaje.asunto(), mensaje.adjuntos(), mensaje.texto());
    }

    /** {@code ana.lopez@correo.com} → {@code an*******@correo.com}. */
    public static String enmascarar(String correo) {
        if (correo == null) {
            return "";
        }
        int arroba = correo.indexOf('@');
        if (arroba <= 0) {
            return "***";
        }
        String usuario = correo.substring(0, arroba);
        String visible = usuario.length() <= 2 ? usuario.substring(0, 1) : usuario.substring(0, 2);
        return visible + "*".repeat(Math.max(3, usuario.length() - visible.length())) + correo.substring(arroba);
    }
}
