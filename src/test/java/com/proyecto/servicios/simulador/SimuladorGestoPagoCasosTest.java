package com.proyecto.servicios.simulador;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoAuthClient;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.client.ProductosClient;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResultado;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import com.proyecto.servicios.util.GestoPagoXmlParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Configuración del modo simulado y casos límite del simulador (payload ilegible, campos nulos, latencia).
 */
@DisplayName("Pruebas Unitarias - Simulador de GestoPago (configuración y casos límite)")
class SimuladorGestoPagoCasosTest {

    private static final GestoPagoCifrador CIFRADOR =
            new GestoPagoCifrador("HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA=", "p5ldmBPdd/9pjC0bDC/nSg==");
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-26T18:00:00Z"), ZoneOffset.UTC);

    private final GestoPagoXmlParser parser = new GestoPagoXmlParser();

    private static Map<String, String> firmado(String json) {
        return Map.of(GestoPagoTransaccionClient.PARAM_SIGNED, CIFRADOR.cifrar(json));
    }

    @Test
    @DisplayName("La configuración registra los tres simuladores en lugar de los clientes Feign")
    void configuracionRegistraLosSimuladores() {
        SimuladorGestoPagoConfig config = new SimuladorGestoPagoConfig();

        ProductosClient catalogo = config.productosClientSimulado();
        GestoPagoAuthClient token = config.gestoPagoAuthClientSimulado();
        GestoPagoTransaccionClient transacciones =
                config.gestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, 0);

        assertInstanceOf(ProductosClientSimulado.class, catalogo);
        assertInstanceOf(GestoPagoAuthClientSimulado.class, token);
        assertInstanceOf(GestoPagoTransaccionClientSimulado.class, transacciones);
        assertTrue(catalogo.getProductListRaw().contains("<RESPONSE>"));
        assertEquals(GestoPagoAuthClientSimulado.VIGENCIA_SEGUNDOS, token.authenticate(1, "d", "p").getExpiresIn());
    }

    @Test
    @DisplayName("Sin el XML del catálogo en el classpath responde como falla del proveedor (502)")
    void catalogoAusente() throws Exception {
        Thread hilo = Thread.currentThread();
        ClassLoader original = hilo.getContextClassLoader();
        try (URLClassLoader vacio = new URLClassLoader(new URL[0], null)) {
            hilo.setContextClassLoader(vacio);
            ProductosClientSimulado catalogo = new ProductosClientSimulado();
            ExternalServiceException ex = assertThrows(ExternalServiceException.class, catalogo::getProductListRaw);
            assertEquals(502, ex.getStatusCode());
        } finally {
            hilo.setContextClassLoader(original);
        }
    }

    @Test
    @DisplayName("Formulario nulo o payload que no es JSON: falla del proveedor (502)")
    void payloadIlegible() {
        GestoPagoTransaccionClientSimulado simulador = new GestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, 0);
        Map<String, String> noJson = firmado("esto no es json");

        assertThrows(ExternalServiceException.class, () -> simulador.confirmTx("Bearer x", null));
        ExternalServiceException ex = assertThrows(ExternalServiceException.class, () -> simulador.sendTx("Bearer x", noJson));
        assertEquals(502, ex.getStatusCode());
    }

    @Test
    @DisplayName("Campos en null equivalen a vacíos: recarga sin referencia ni monto es exitosa y sin MONTO")
    void camposNulos() {
        GestoPagoTransaccionClientSimulado simulador = new GestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, 0);

        GestoPagoTxResultado r = parser.parsear(simulador.sendTx("Bearer x",
                firmado("{\"telefono\":\"5555555551\",\"referencia\":null,\"montoPago\":null,\"upc\":\"TXN1\"}")));

        assertTrue(r.esExitosa());
        assertNull(r.getMonto());
        assertEquals("2026-11-26 18:00:00", r.getFecha());
    }

    @Test
    @DisplayName("verifyReference sin referencia la reporta como no encontrada")
    void verificacionSinReferencia() {
        GestoPagoTransaccionClientSimulado simulador = new GestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, 0);

        assertTrue(parser.parsearVerificacion(simulador.verifyReference("Bearer x", firmado("{\"upc\":\"R\"}")))
                .esReferenciaInvalida());
    }

    @Test
    @DisplayName("Con latencia configurada espera antes de responder; si interrumpen el hilo conserva la interrupción")
    void latencia() {
        GestoPagoTransaccionClientSimulado lento = new GestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, 50);
        Map<String, String> form = firmado("{\"telefono\":\"5555555551\",\"upc\":\"TXL1\"}");

        long inicio = System.nanoTime();
        assertTrue(parser.parsear(lento.sendTx("Bearer x", form)).esExitosa());
        assertTrue((System.nanoTime() - inicio) / 1_000_000 >= 45, "debe esperar la latencia configurada");

        Thread.currentThread().interrupt();
        try {
            assertTrue(parser.parsear(lento.sendTx("Bearer x", form)).esExitosa());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            assertTrue(Thread.interrupted(), "se limpia la interrupción para no afectar otras pruebas");
        }
    }

    @Test
    @DisplayName("Una latencia negativa se toma como 0")
    void latenciaNegativa() {
        GestoPagoTransaccionClientSimulado simulador = new GestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, -5);

        assertTrue(parser.parsear(simulador.sendTx("Bearer x", firmado("{\"telefono\":\"5555555551\",\"upc\":\"TXL2\"}")))
                .esExitosa());
    }
}
