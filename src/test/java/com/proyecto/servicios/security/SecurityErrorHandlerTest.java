package com.proyecto.servicios.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.firewall.RequestRejectedException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Los rechazos de Spring Security responden con el mismo sobre JSON ({@code RespuestaApi}) que el resto de la API,
 * que es lo que la web y la app leen para mostrar el mensaje.
 */
@DisplayName("Pruebas Unitarias - SecurityErrorHandler")
class SecurityErrorHandlerTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final SecurityErrorHandler manejador = new SecurityErrorHandler(objectMapper);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/clientes");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private JsonNode cuerpo() throws Exception {
        assertEquals("application/json", response.getContentType().split(";")[0]);
        assertEquals("UTF-8", response.getCharacterEncoding());
        return objectMapper.readTree(response.getContentAsByteArray());
    }

    @Test
    @DisplayName("401 sin token: explica cómo enviarlo y dónde obtenerlo")
    void sinToken() throws Exception {
        manejador.commence(request, response, new InsufficientAuthenticationException("sin token"));

        assertEquals(401, response.getStatus());
        JsonNode json = cuerpo();
        assertEquals(CodigoRespuestaEnum.ERROR_NO_AUTENTICADO.getCodigo(), json.get("codigo").asInt());
        assertTrue(json.get("detalle").asText().contains("Authorization: Bearer"), json.toString());
    }

    @Test
    @DisplayName("401 con token rechazado: el detalle es el motivo que dejó el filtro JWT")
    void tokenRechazado() throws Exception {
        request.setAttribute(JwtAuthenticationFilter.ATRIBUTO_ERROR_TOKEN, "El token de acceso ha expirado");

        manejador.commence(request, response, new InsufficientAuthenticationException("rechazado"));

        assertEquals(401, response.getStatus());
        assertEquals("El token de acceso ha expirado", cuerpo().get("detalle").asText());
    }

    @Test
    @DisplayName("403 por rol: la operación está reservada para ejecutivos")
    void accesoDenegado() throws Exception {
        manejador.handle(request, response, new AccessDeniedException("denegado"));

        assertEquals(403, response.getStatus());
        JsonNode json = cuerpo();
        assertEquals(CodigoRespuestaEnum.ERROR_ACCESO_DENEGADO.getCodigo(), json.get("codigo").asInt());
        assertTrue(json.get("detalle").asText().contains("ejecutivos"));
    }

    @Test
    @DisplayName("400 cuando el firewall rechaza la URL (segmentos vacíos o caracteres peligrosos)")
    void urlRechazada() throws Exception {
        manejador.handle(request, response, new RequestRejectedException("The request was rejected because the URL contained '//'"));

        assertEquals(400, response.getStatus());
        JsonNode json = cuerpo();
        assertEquals(CodigoRespuestaEnum.ERROR_PARAMETRO_INVALIDO.getCodigo(), json.get("codigo").asInt());
        assertFalse(json.has("errores"), "sin errores por campo no se envía la propiedad");
    }
}
