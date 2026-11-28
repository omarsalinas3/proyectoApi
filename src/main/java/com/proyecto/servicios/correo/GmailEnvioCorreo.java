package com.proyecto.servicios.correo;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.activation.DataHandler;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;

/**
 * Envío con la API de Gmail ({@code users.messages.send}) por HTTPS, que Render sí permite (bloquea SMTP).
 *
 * <p>Usa OAuth 2.0 con un refresh token de la cuenta de Gmail remitente (scope {@code gmail.send}): con él obtiene un
 * access token de una hora, lo reutiliza mientras está vigente y arma el correo en MIME (texto, HTML y adjuntos).
 * El client secret y el refresh token solo viajan a {@code oauth2.googleapis.com}; nunca se registran.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "correo.proveedor", havingValue = "gmail")
public class GmailEnvioCorreo implements EnvioCorreo {

    static final String URL_TOKEN = "https://oauth2.googleapis.com/token";
    static final String URL_ENVIO = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";
    /** Margen para no usar un access token a punto de vencer. */
    private static final long MARGEN_SEGUNDOS = 60;

    private final RestClient cliente;
    private final String clientId;
    private final String clientSecret;
    private final String refreshToken;
    private final String remitente;
    private final String nombreRemitente;
    private final Clock clock;

    private String accessToken;
    private Instant venceToken = Instant.EPOCH;

    @Autowired
    public GmailEnvioCorreo(@Value("${correo.gmail.client-id:}") String clientId,
                            @Value("${correo.gmail.client-secret:}") String clientSecret,
                            @Value("${correo.gmail.refresh-token:}") String refreshToken,
                            @Value("${correo.remitente:}") String remitente,
                            @Value("${correo.remitente-nombre:Banco Fiera}") String nombreRemitente,
                            Clock clock) {
        this(RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()), clientId, clientSecret, refreshToken,
                remitente, nombreRemitente, clock);
    }

    GmailEnvioCorreo(RestClient.Builder builder, String clientId, String clientSecret, String refreshToken,
                     String remitente, String nombreRemitente, Clock clock) {
        exigir(clientId, "GMAIL_CLIENT_ID");
        exigir(clientSecret, "GMAIL_CLIENT_SECRET");
        exigir(refreshToken, "GMAIL_REFRESH_TOKEN");
        exigir(remitente, "CORREO_REMITENTE (la cuenta de Gmail que autorizó el envío)");
        this.cliente = builder.build();
        this.clientId = clientId.trim();
        this.clientSecret = clientSecret.trim();
        this.refreshToken = refreshToken.trim();
        this.remitente = remitente.trim();
        this.nombreRemitente = nombreRemitente;
        this.clock = clock;
    }

    private static void exigir(String valor, String variable) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException("correo.proveedor=gmail requiere " + variable);
        }
    }

    @Override
    public void enviar(MensajeCorreo mensaje) {
        try {
            String raw = Base64.getUrlEncoder().encodeToString(mime(mensaje));
            cliente.post()
                    .uri(URL_ENVIO)
                    .headers(h -> h.setBearerAuth(accessToken()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("raw", raw))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Correo \"{}\" enviado con Gmail a {}", mensaje.asunto(), RegistroEnvioCorreo.enmascarar(mensaje.para()));
        } catch (RestClientException e) {
            // Un 401 puede ser un access token revocado antes de tiempo: el siguiente envío pide otro
            invalidarToken();
            throw new CorreoNoEnviadoException("Gmail no aceptó el correo: " + e.getMessage(), e);
        } catch (MessagingException | IOException e) {
            throw new CorreoNoEnviadoException("No fue posible armar el correo: " + e.getMessage(), e);
        }
    }

    /** Access token vigente; lo renueva con el refresh token cuando falta menos de un minuto para que venza. */
    synchronized String accessToken() {
        Instant ahora = Instant.now(clock);
        if (accessToken != null && ahora.isBefore(venceToken.minusSeconds(MARGEN_SEGUNDOS))) {
            return accessToken;
        }
        MultiValueMap<String, String> formulario = new LinkedMultiValueMap<>();
        formulario.add("grant_type", "refresh_token");
        formulario.add("client_id", clientId);
        formulario.add("client_secret", clientSecret);
        formulario.add("refresh_token", refreshToken);
        RespuestaToken r = cliente.post()
                .uri(URL_TOKEN)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formulario)
                .retrieve()
                .body(RespuestaToken.class);
        if (r == null || r.accessToken() == null || r.accessToken().isBlank()) {
            throw new CorreoNoEnviadoException("Google no devolvió un access token para Gmail", null);
        }
        accessToken = r.accessToken();
        venceToken = ahora.plusSeconds(r.expiresIn() != null ? r.expiresIn() : 3600);
        return accessToken;
    }

    private synchronized void invalidarToken() {
        accessToken = null;
        venceToken = Instant.EPOCH;
    }

    /** Correo MIME: texto y HTML como alternativas y, si hay, los adjuntos. */
    byte[] mime(MensajeCorreo mensaje) throws MessagingException, IOException {
        MimeMessage correo = new MimeMessage(Session.getInstance(new Properties()));
        correo.setFrom(direccion(remitente, nombreRemitente));
        correo.setRecipient(MimeMessage.RecipientType.TO, direccion(mensaje.para(), mensaje.nombrePara()));
        correo.setSubject(mensaje.asunto(), StandardCharsets.UTF_8.name());

        MimeMultipart alternativas = new MimeMultipart("alternative");
        MimeBodyPart texto = new MimeBodyPart();
        texto.setText(mensaje.texto() != null ? mensaje.texto() : "", StandardCharsets.UTF_8.name());
        alternativas.addBodyPart(texto);
        MimeBodyPart html = new MimeBodyPart();
        html.setContent(mensaje.html(), "text/html; charset=UTF-8");
        alternativas.addBodyPart(html);

        if (mensaje.adjuntos().isEmpty()) {
            correo.setContent(alternativas);
        } else {
            MimeMultipart mixto = new MimeMultipart("mixed");
            MimeBodyPart cuerpo = new MimeBodyPart();
            cuerpo.setContent(alternativas);
            mixto.addBodyPart(cuerpo);
            for (MensajeCorreo.Adjunto a : mensaje.adjuntos()) {
                MimeBodyPart adjunto = new MimeBodyPart();
                adjunto.setDataHandler(new DataHandler(new ByteArrayDataSource(a.contenido(), tipo(a.nombre()))));
                adjunto.setFileName(a.nombre());
                mixto.addBodyPart(adjunto);
            }
            correo.setContent(mixto);
        }
        correo.saveChanges();
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        correo.writeTo(salida);
        return salida.toByteArray();
    }

    private static InternetAddress direccion(String correo, String nombre) throws UnsupportedEncodingException {
        return nombre == null || nombre.isBlank()
                ? new InternetAddress(correo, null, StandardCharsets.UTF_8.name())
                : new InternetAddress(correo, nombre, StandardCharsets.UTF_8.name());
    }

    private static String tipo(String nombreArchivo) {
        return nombreArchivo.toLowerCase().endsWith(".pdf") ? MediaType.APPLICATION_PDF_VALUE : MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    /** Respuesta de {@code oauth2.googleapis.com/token}. */
    record RespuestaToken(@JsonProperty("access_token") String accessToken, @JsonProperty("expires_in") Long expiresIn) {
    }
}
