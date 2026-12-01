package com.proyecto.servicios.correo;

import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Envío con la API de Gmail sin llamar a Google: se simulan los endpoints de token y de envío y se lee de vuelta el
 * correo MIME que se habría mandado.
 */
@DisplayName("Pruebas Unitarias - Envío de correo con la API de Gmail (OAuth)")
class GmailEnvioCorreoTest {

    private static final String TOKEN_JSON = "{\"access_token\":\"ya29.prueba\",\"expires_in\":3599,\"token_type\":\"Bearer\"}";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
    private final RelojMovible reloj = new RelojMovible(Instant.parse("2026-11-27T18:00:00Z"));
    private final GmailEnvioCorreo gmail = new GmailEnvioCorreo(builder, " id-cliente ", "secreto", "refresh", "pagos@gmail.com",
            "Pagos de Servicios", reloj);

    private void esperarToken() {
        servidor.expect(once(), requestTo(GmailEnvioCorreo.URL_TOKEN))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().formData(formulario()))
                .andRespond(withSuccess(TOKEN_JSON, MediaType.APPLICATION_JSON));
    }

    private static org.springframework.util.MultiValueMap<String, String> formulario() {
        org.springframework.util.LinkedMultiValueMap<String, String> f = new org.springframework.util.LinkedMultiValueMap<>();
        f.add("grant_type", "refresh_token");
        f.add("client_id", "id-cliente");
        f.add("client_secret", "secreto");
        f.add("refresh_token", "refresh");
        return f;
    }

    private static MimeMessage leer(String raw) throws Exception {
        byte[] bytes = Base64.getUrlDecoder().decode(raw);
        return new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(bytes));
    }

    @Test
    @DisplayName("Obtiene el access token con el refresh token, lo reutiliza y envía el MIME en base64url")
    void enviaConToken() throws Exception {
        AtomicReference<String> raw = new AtomicReference<>();
        esperarToken();
        servidor.expect(requestTo(GmailEnvioCorreo.URL_ENVIO))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer ya29.prueba"))
                .andExpect(r -> raw.set(new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(((org.springframework.mock.http.client.MockClientHttpRequest) r).getBodyAsString()).get("raw").asText()))
                .andRespond(withSuccess("{\"id\":\"1\"}", MediaType.APPLICATION_JSON));
        servidor.expect(requestTo(GmailEnvioCorreo.URL_ENVIO))
                .andExpect(header("Authorization", "Bearer ya29.prueba"))
                .andRespond(withSuccess("{\"id\":\"2\"}", MediaType.APPLICATION_JSON));

        gmail.enviar(PlantillasCorreo.codigoRegistro("ana@correo.com", "Ana López", "482913", 5));
        reloj.avanzar(1000);
        gmail.enviar(PlantillasCorreo.codigoRegistro("ana@correo.com", null, "111222", 5));

        servidor.verify();
        MimeMessage correo = leer(raw.get());
        assertEquals("Confirma tu correo: 482913", correo.getSubject());
        assertTrue(correo.getFrom()[0].toString().contains("pagos@gmail.com"));
        assertTrue(correo.getAllRecipients()[0].toString().contains("ana@correo.com"));
        Multipart alternativas = (Multipart) correo.getContent();
        assertEquals(2, alternativas.getCount());
        assertTrue(alternativas.getBodyPart(0).getContent().toString().contains("482913"));
        assertTrue(alternativas.getBodyPart(1).isMimeType("text/html"));
    }

    @Test
    @DisplayName("Con adjuntos arma multipart/mixed y el PDF va como archivo adjunto")
    void conAdjunto() throws Exception {
        byte[] pdf = "%PDF-1.4 prueba".getBytes(StandardCharsets.US_ASCII);
        MimeMessage correo = new MimeMessage(Session.getInstance(new Properties()),
                new ByteArrayInputStream(gmail.mime(PlantillasCorreo.ticketDePago("ana@correo.com", "Ana",
                        new DetalleTicketCorreo("CFE", "CFE", "$10.00", "hoy", "Referencia", "123", "123", "TXABC",
                                "Código GP-01", "•••• 1", "Pago aplicado", null), pdf))));

        Multipart mixto = (Multipart) correo.getContent();
        assertTrue(correo.isMimeType("multipart/mixed"));
        assertEquals(2, mixto.getCount());
        Part adjunto = mixto.getBodyPart(1);
        assertEquals("ticket-TXABC.pdf", adjunto.getFileName());
        assertTrue(adjunto.isMimeType("application/pdf"));
        assertArrayEquals(pdf, adjunto.getInputStream().readAllBytes());

        byte[] otro = gmail.mime(new MensajeCorreo("ana@correo.com", null, "A", "<p/>", null,
                List.of(new MensajeCorreo.Adjunto("datos.bin", new byte[]{1}))));
        MimeMessage conBinario = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(otro));
        assertTrue(((Multipart) conBinario.getContent()).getBodyPart(1).isMimeType("application/octet-stream"));
    }

    @Test
    @DisplayName("El access token se renueva cuando está por vencer")
    void renuevaToken() {
        esperarToken();
        servidor.expect(once(), requestTo(GmailEnvioCorreo.URL_TOKEN))
                .andRespond(withSuccess("{\"access_token\":\"ya29.nuevo\"}", MediaType.APPLICATION_JSON));

        assertEquals("ya29.prueba", gmail.accessToken());
        reloj.avanzar(3599 - 30);
        assertEquals("ya29.nuevo", gmail.accessToken());
        servidor.verify();
    }

    @Test
    @DisplayName("Si Google rechaza el envío se informa y el siguiente envío pide un token nuevo")
    void rechazoInvalidaToken() {
        esperarToken();
        servidor.expect(requestTo(GmailEnvioCorreo.URL_ENVIO)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        esperarToken();
        servidor.expect(requestTo(GmailEnvioCorreo.URL_ENVIO)).andRespond(withSuccess());
        MensajeCorreo m = new MensajeCorreo("ana@correo.com", null, "A", "<p/>", "a", null);

        assertThrows(CorreoNoEnviadoException.class, () -> gmail.enviar(m));
        assertDoesNotThrow(() -> gmail.enviar(m));
        servidor.verify();
    }

    @Test
    @DisplayName("Un refresh token revocado o una respuesta sin access token impiden enviar")
    void tokenInvalido() {
        servidor.expect(requestTo(GmailEnvioCorreo.URL_TOKEN))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("{\"error\":\"invalid_grant\"}").contentType(MediaType.APPLICATION_JSON));
        servidor.expect(requestTo(GmailEnvioCorreo.URL_TOKEN))
                .andRespond(withSuccess("{\"access_token\":\" \"}", MediaType.APPLICATION_JSON));
        MensajeCorreo m = new MensajeCorreo("ana@correo.com", null, "A", "<p/>", "a", null);

        assertThrows(CorreoNoEnviadoException.class, () -> gmail.enviar(m));
        CorreoNoEnviadoException sinToken = assertThrows(CorreoNoEnviadoException.class, () -> gmail.enviar(m));
        assertTrue(sinToken.getMessage().contains("access token"), sinToken.getMessage());
    }

    @Test
    @DisplayName("Sin credenciales completas no arranca (falla al configurar, no al primer envío)")
    void configuracionIncompleta() {
        RestClient.Builder b = RestClient.builder();
        Clock c = Clock.systemUTC();
        assertThrows(IllegalStateException.class, () -> new GmailEnvioCorreo(b, "", "s", "r", "a@b.com", "X", c));
        assertThrows(IllegalStateException.class, () -> new GmailEnvioCorreo(b, "i", null, "r", "a@b.com", "X", c));
        assertThrows(IllegalStateException.class, () -> new GmailEnvioCorreo(b, "i", "s", " ", "a@b.com", "X", c));
        assertThrows(IllegalStateException.class, () -> new GmailEnvioCorreo(b, "i", "s", "r", null, "X", c));
        assertNotNull(new GmailEnvioCorreo("i", "s", "r", "a@b.com", "X", c));
    }

    /** Reloj que avanza a voluntad para probar el vencimiento del access token. */
    private static final class RelojMovible extends Clock {
        private Instant ahora;

        RelojMovible(Instant inicio) {
            this.ahora = inicio;
        }

        void avanzar(long segundos) {
            ahora = ahora.plusSeconds(segundos);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }
}
