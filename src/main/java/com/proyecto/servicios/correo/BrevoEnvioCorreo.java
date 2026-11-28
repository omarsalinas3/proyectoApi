package com.proyecto.servicios.correo;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Envío con la API transaccional de Brevo ({@code POST /v3/smtp/email}) por HTTPS, que Render sí permite.
 *
 * <p>Requiere {@code BREVO_API_KEY} y un remitente verificado en Brevo ({@code CORREO_REMITENTE}). La llave solo se
 * envía en el encabezado {@code api-key}; nunca se registra.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "correo.proveedor", havingValue = "brevo")
public class BrevoEnvioCorreo implements EnvioCorreo {

    static final String RUTA_ENVIO = "/v3/smtp/email";

    private final RestClient cliente;
    private final String remitente;
    private final String nombreRemitente;

    @Autowired
    public BrevoEnvioCorreo(@Value("${correo.brevo.url:https://api.brevo.com}") String url,
                            @Value("${correo.brevo.api-key:}") String apiKey,
                            @Value("${correo.remitente:}") String remitente,
                            @Value("${correo.remitente-nombre:Banco Fiera}") String nombreRemitente) {
        // Cliente HTTP del JDK: el httpclient5 del proyecto no es compatible con el que esperaría RestClient por defecto
        this(RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()).baseUrl(url), apiKey, remitente,
                nombreRemitente);
    }

    BrevoEnvioCorreo(RestClient.Builder builder, String apiKey, String remitente, String nombreRemitente) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("correo.proveedor=brevo requiere BREVO_API_KEY");
        }
        if (remitente == null || remitente.isBlank()) {
            throw new IllegalStateException("correo.proveedor=brevo requiere CORREO_REMITENTE (un remitente verificado en Brevo)");
        }
        this.cliente = builder.defaultHeader("api-key", apiKey.trim()).build();
        this.remitente = remitente.trim();
        this.nombreRemitente = nombreRemitente;
    }

    @Override
    public void enviar(MensajeCorreo mensaje) {
        try {
            cliente.post()
                    .uri(RUTA_ENVIO)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(cuerpo(mensaje))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Correo \"{}\" enviado con Brevo a {}", mensaje.asunto(), RegistroEnvioCorreo.enmascarar(mensaje.para()));
        } catch (RestClientException e) {
            throw new CorreoNoEnviadoException("Brevo no aceptó el correo: " + e.getMessage(), e);
        }
    }

    Map<String, Object> cuerpo(MensajeCorreo mensaje) {
        Map<String, Object> destinatario = new LinkedHashMap<>();
        destinatario.put("email", mensaje.para());
        if (mensaje.nombrePara() != null && !mensaje.nombrePara().isBlank()) {
            destinatario.put("name", mensaje.nombrePara());
        }
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("sender", Map.of("email", remitente, "name", nombreRemitente));
        cuerpo.put("to", List.of(destinatario));
        cuerpo.put("subject", mensaje.asunto());
        cuerpo.put("htmlContent", mensaje.html());
        if (mensaje.texto() != null) {
            cuerpo.put("textContent", mensaje.texto());
        }
        if (!mensaje.adjuntos().isEmpty()) {
            List<Map<String, String>> adjuntos = new ArrayList<>();
            for (MensajeCorreo.Adjunto a : mensaje.adjuntos()) {
                adjuntos.add(Map.of("name", a.nombre(), "content", Base64.getEncoder().encodeToString(a.contenido())));
            }
            cuerpo.put("attachment", adjuntos);
        }
        return cuerpo;
    }
}
