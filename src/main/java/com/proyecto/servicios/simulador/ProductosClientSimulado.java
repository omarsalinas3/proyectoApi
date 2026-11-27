package com.proyecto.servicios.simulador;

import com.proyecto.servicios.client.ProductosClient;
import com.proyecto.servicios.exception.ExternalServiceException;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Catálogo simulado: devuelve el XML de {@code simulador/catalogo-gestopago.xml} con la misma estructura que
 * {@code getProductList.do} (recargas, pagos de servicio con su producto de consulta y productos no operables).
 */
public class ProductosClientSimulado implements ProductosClient {

    static final String RECURSO_CATALOGO = "simulador/catalogo-gestopago.xml";

    @Override
    public String getProductListRaw() {
        try (InputStream entrada = new ClassPathResource(RECURSO_CATALOGO).getInputStream()) {
            return new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ExternalServiceException("No se encontró el catálogo del simulador de GestoPago", e, 502);
        }
    }
}
