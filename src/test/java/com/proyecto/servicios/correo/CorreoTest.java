package com.proyecto.servicios.correo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Envío de correo: petición a la API de Brevo (sin llamar al servicio real), plantillas y modo registro.
 */
@DisplayName("Pruebas Unitarias - Correo (Brevo, plantillas y modo registro)")
class CorreoTest {

    @Nested
    @DisplayName("BrevoEnvioCorreo")
    class Brevo {

        private final RestClient.Builder builder = RestClient.builder().baseUrl("https://api.brevo.test");
        private final MockRestServiceServer servidor = MockRestServiceServer.bindTo(builder).build();
        private final BrevoEnvioCorreo brevo = new BrevoEnvioCorreo(builder, " llave-de-prueba ", "pagos@correo.com", "Pagos");

        @Test
        @DisplayName("Envía remitente, destinatario, asunto, HTML, texto y adjuntos en Base64 con la llave en api-key")
        void enviaPeticion() {
            byte[] pdf = "%PDF-1.4".getBytes(StandardCharsets.US_ASCII);
            servidor.expect(requestTo("https://api.brevo.test/v3/smtp/email"))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("api-key", "llave-de-prueba"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.sender.email").value("pagos@correo.com"))
                    .andExpect(jsonPath("$.sender.name").value("Pagos"))
                    .andExpect(jsonPath("$.to[0].email").value("ana@correo.com"))
                    .andExpect(jsonPath("$.to[0].name").value("Ana"))
                    .andExpect(jsonPath("$.subject").value("Asunto"))
                    .andExpect(jsonPath("$.htmlContent").value("<p>hola</p>"))
                    .andExpect(jsonPath("$.textContent").value("hola"))
                    .andExpect(jsonPath("$.attachment[0].name").value("ticket.pdf"))
                    .andExpect(jsonPath("$.attachment[0].content").value(Base64.getEncoder().encodeToString(pdf)))
                    .andRespond(withSuccess("{\"messageId\":\"<1@brevo>\"}", MediaType.APPLICATION_JSON));

            brevo.enviar(new MensajeCorreo("ana@correo.com", "Ana", "Asunto", "<p>hola</p>", "hola",
                    List.of(new MensajeCorreo.Adjunto("ticket.pdf", pdf))));

            servidor.verify();
        }

        @Test
        @DisplayName("Sin nombre ni texto ni adjuntos se omiten esos campos")
        void cuerpoMinimo() {
            Map<String, Object> cuerpo = brevo.cuerpo(new MensajeCorreo("ana@correo.com", " ", "A", "<p/>", null, null));

            assertFalse(cuerpo.containsKey("textContent"));
            assertFalse(cuerpo.containsKey("attachment"));
            assertEquals(List.of(Map.of("email", "ana@correo.com")), cuerpo.get("to"));
            assertEquals(List.of(Map.of("email", "ana@correo.com")),
                    brevo.cuerpo(new MensajeCorreo("ana@correo.com", null, "A", "<p/>", null, List.of())).get("to"));
        }

        @Test
        @DisplayName("Un rechazo de Brevo (ej. remitente no verificado) se informa como CorreoNoEnviadoException")
        void rechazo() {
            servidor.expect(requestTo("https://api.brevo.test/v3/smtp/email"))
                    .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("{\"code\":\"invalid_parameter\"}"));
            MensajeCorreo mensaje = new MensajeCorreo("ana@correo.com", null, "A", "<p/>", null, null);

            assertThrows(CorreoNoEnviadoException.class, () -> brevo.enviar(mensaje));
        }

        @Test
        @DisplayName("Sin llave o sin remitente no arranca (falla al configurar, no al primer envío)")
        void configuracionIncompleta() {
            RestClient.Builder b = RestClient.builder();
            assertThrows(IllegalStateException.class, () -> new BrevoEnvioCorreo(b, null, "a@b.com", "X"));
            assertThrows(IllegalStateException.class, () -> new BrevoEnvioCorreo(b, " ", "a@b.com", "X"));
            assertThrows(IllegalStateException.class, () -> new BrevoEnvioCorreo(b, "k", null, "X"));
            assertThrows(IllegalStateException.class, () -> new BrevoEnvioCorreo(b, "k", "", "X"));
            assertNotNull(new BrevoEnvioCorreo("https://api.brevo.test", "k", "a@b.com", "X"));
        }
    }

    @Nested
    @DisplayName("Plantillas y modo registro")
    class Plantillas {

        @Test
        @DisplayName("Código: asunto, HTML y texto con el código y la vigencia; el nombre se escapa")
        void codigo() {
            MensajeCorreo m = PlantillasCorreo.codigoRegistro("ana@correo.com", "<b>Ana</b>", "482913", 5);

            assertEquals("Confirma tu correo: 482913", m.asunto());
            assertTrue(m.html().contains("482913"));
            assertTrue(m.html().contains("&lt;b&gt;Ana&lt;/b&gt;"), "el nombre debe escaparse");
            assertFalse(m.html().contains("<b>Ana</b>"));
            assertTrue(m.texto().contains("Tu código para confirmar tu correo es: 482913"));
            assertTrue(m.texto().contains("5 minutos"));
            assertTrue(m.adjuntos().isEmpty());
            assertTrue(PlantillasCorreo.codigoRegistro("a@b.com", null, "1", 5).texto().startsWith("Hola:"));
        }

        private DetalleTicketCorreo detalle(String servicio, String numAut, String codigo, String leyenda) {
            return new DetalleTicketCorreo(servicio, servicio + " $50", "$50.00", "30/11/2026 23:37:00", "Teléfono", "5560616987",
                    numAut, "TXABC", codigo, "•••• 2328", "Explicación del resultado", leyenda);
        }

        @Test
        @DisplayName("Ticket exitoso: saludo, datos de la operación, información del producto y el PDF adjunto")
        void ticket() {
            byte[] pdf = {1, 2, 3};
            MensajeCorreo m = PlantillasCorreo.ticketDePago("ana@correo.com", "Ana",
                    detalle("CFE & Luz", "100024988", "Código GP-01", "Paga antes de la <fecha> limite"), pdf);

            assertEquals("Ticket de tu pago TXABC", m.asunto());
            assertTrue(m.texto().startsWith("Hola Ana, este es el ticket de tu operación."));
            assertTrue(m.html().contains("CFE &amp; Luz") && m.html().contains("Pago exitoso"));
            assertTrue(m.html().contains("Información del producto") && m.html().contains("Paga antes de la &lt;fecha&gt; limite"));
            assertTrue(m.texto().contains("Número de autorización: 100024988") && m.texto().contains("$50.00"));
            assertTrue(m.texto().contains("Si no reconoces esta operación") && m.texto().contains("No respondas a este correo"));
            assertFalse(PlantillasCorreo.ticketDePago("a@b.com", "Ana", detalle("CFE", "1", "Código GP-01", null), pdf).html()
                    .contains("Información del producto"));
            assertEquals(new MensajeCorreo.Adjunto("ticket-TXABC.pdf", pdf), m.adjuntos().get(0));
            assertArrayEquals(pdf, m.adjuntos().get(0).contenido());
        }

        @Test
        @DisplayName("Ticket rechazado: estatus, número de autorización -1, código GP y la leyenda del producto")
        void rechazo() {
            MensajeCorreo m = PlantillasCorreo.ticketDeRechazo("ana@correo.com", "Ana",
                    detalle("Telcel", "-1", "Código GP-55", "Comunícate al *264"), new byte[]{1});
            assertEquals("Operación rechazada TXABC", m.asunto());
            assertTrue(m.html().contains("Pago rechazado") && m.html().contains("GP-55"));
            assertTrue(m.texto().contains("Número de autorización: -1"));
            assertTrue(m.texto().contains("Información del producto\nComunícate al *264"));
        }

        @Test
        @DisplayName("El adjunto copia los bytes (no se puede modificar desde fuera) y se compara por contenido")
        void adjuntoInmutable() {
            byte[] datos = {1, 2};
            MensajeCorreo.Adjunto a = new MensajeCorreo.Adjunto("x.pdf", datos);
            datos[0] = 9;
            a.contenido()[1] = 9;

            assertArrayEquals(new byte[]{1, 2}, a.contenido());
            assertEquals(a, new MensajeCorreo.Adjunto("x.pdf", new byte[]{1, 2}));
            assertEquals(a.hashCode(), new MensajeCorreo.Adjunto("x.pdf", new byte[]{1, 2}).hashCode());
            assertNotEquals(a, new MensajeCorreo.Adjunto("y.pdf", new byte[]{1, 2}));
            assertNotEquals(a, "x.pdf");
            assertEquals("Adjunto[x.pdf, 2 bytes]", a.toString());
            assertEquals(0, new MensajeCorreo.Adjunto("v.pdf", null).contenido().length);
        }

        @Test
        @DisplayName("Enmascarar correo: deja ver el inicio y el dominio")
        void enmascarar() {
            assertEquals("an*******@correo.com", RegistroEnvioCorreo.enmascarar("ana.lopez@correo.com"));
            assertEquals("a***@x.mx", RegistroEnvioCorreo.enmascarar("a@x.mx"));
            assertEquals("a***@x.mx", RegistroEnvioCorreo.enmascarar("ab@x.mx"));
            assertEquals("ab***@x.mx", RegistroEnvioCorreo.enmascarar("abc@x.mx"));
            assertEquals("***", RegistroEnvioCorreo.enmascarar("sin-arroba"));
            assertEquals("***", RegistroEnvioCorreo.enmascarar("@x.mx"));
            assertEquals("", RegistroEnvioCorreo.enmascarar(null));
        }

        @Test
        @DisplayName("Modo registro: no envía nada ni falla")
        void modoRegistro() {
            RegistroEnvioCorreo registro = new RegistroEnvioCorreo();
            MensajeCorreo m = PlantillasCorreo.codigoRegistro("ana@correo.com", "Ana", "123456", 5);
            assertDoesNotThrow(() -> registro.enviar(m));
        }
    }
}
