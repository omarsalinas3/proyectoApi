package com.proyecto.servicios.client.decoder;

import com.proyecto.servicios.exception.ExternalServiceAuthException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ExternalServiceTimeoutException;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Traducción de los estados HTTP del catálogo de GestoPago a excepciones del dominio, que deciden si se usa la copia
 * local (5xx, timeout) o si se propaga el error de autenticación (401/403).
 */
@DisplayName("Pruebas Unitarias - ProductosErrorDecoder")
class ProductosErrorDecoderTest {

    private static final String METODO = "ProductosClient#getProductListRaw()";
    private final ProductosErrorDecoder decoder = new ProductosErrorDecoder();

    private static Response respuesta(int status, String razon) {
        return Response.builder()
                .status(status)
                .reason(razon)
                .headers(Map.of())
                .request(Request.create(Request.HttpMethod.GET, "https://gestopago.test/getProductList.do", Map.of(),
                        null, StandardCharsets.UTF_8, null))
                .build();
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    @DisplayName("401 y 403: error de autenticación con el mismo estado")
    void autenticacion(int status) {
        Exception ex = decoder.decode(METODO, respuesta(status, "Forbidden"));

        ExternalServiceAuthException auth = assertInstanceOf(ExternalServiceAuthException.class, ex);
        assertEquals(status, auth.getStatusCode());
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 504})
    @DisplayName("408 y 504: timeout")
    void timeout(int status) {
        assertInstanceOf(ExternalServiceTimeoutException.class, decoder.decode(METODO, respuesta(status, "Timeout")));
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 500, 502, 503})
    @DisplayName("404 y 5xx conocidos: error del servicio externo con su estado")
    void erroresDelServicio(int status) {
        ExternalServiceException ex = assertInstanceOf(ExternalServiceException.class,
                decoder.decode(METODO, respuesta(status, "Error")));

        assertEquals(status, ex.getStatusCode());
    }

    @Test
    @DisplayName("Otro 4xx: petición incorrecta con la razón del proveedor (o 'Sin descripción')")
    void otro4xx() {
        ExternalServiceException conRazon = (ExternalServiceException) decoder.decode(METODO, respuesta(422, "Unprocessable"));
        ExternalServiceException sinRazon = (ExternalServiceException) decoder.decode(METODO, respuesta(400, null));

        assertTrue(conRazon.getMessage().endsWith("Unprocessable"), conRazon.getMessage());
        assertEquals(422, conRazon.getStatusCode());
        assertTrue(sinRazon.getMessage().endsWith("Sin descripción"), sinRazon.getMessage());
    }

    @Test
    @DisplayName("Cualquier otro estado lo resuelve el decodificador por defecto de Feign")
    void porDefecto() {
        Exception ex = decoder.decode(METODO, respuesta(505, "HTTP Version Not Supported"));
        Exception redireccion = decoder.decode(METODO, respuesta(302, "Found"));

        FeignException feign = assertInstanceOf(FeignException.class, ex);
        assertEquals(505, feign.status());
        assertEquals(302, assertInstanceOf(FeignException.class, redireccion).status());
    }
}
