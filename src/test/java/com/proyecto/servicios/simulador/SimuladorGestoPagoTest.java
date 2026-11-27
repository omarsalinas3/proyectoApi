package com.proyecto.servicios.simulador;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.model.gestopago.GestoPagoAuthResponse;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResultado;
import com.proyecto.servicios.model.gestopago.GestoPagoVerificacionResultado;
import com.proyecto.servicios.model.producto.xml.ResponseXml;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import com.proyecto.servicios.util.GestoPagoXmlParser;
import jakarta.xml.bind.JAXBContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * El simulador debe responder exactamente el XML que el backend sabe interpretar, con los escenarios documentados.
 */
class SimuladorGestoPagoTest {

    /** Par de llave/IV de prueba de la documentación de GestoPago (no es un secreto de producción). */
    private static final GestoPagoCifrador CIFRADOR =
            new GestoPagoCifrador("HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA=", "p5ldmBPdd/9pjC0bDC/nSg==");
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-24T18:00:00Z"), ZoneOffset.UTC);

    private final GestoPagoTransaccionClientSimulado simulador =
            new GestoPagoTransaccionClientSimulado(CIFRADOR, new ObjectMapper(), RELOJ, 0);
    private final GestoPagoXmlParser parser = new GestoPagoXmlParser();

    private static Map<String, String> formulario(String json) {
        return Map.of(GestoPagoTransaccionClient.PARAM_RANDOM, "1", GestoPagoTransaccionClient.PARAM_SIGNED, CIFRADOR.cifrar(json));
    }

    private static Map<String, String> recarga(String telefono, String upc) {
        return formulario("{\"idProducto\":582,\"idServicio\":133,\"telefono\":\"" + telefono + "\",\"upc\":\"" + upc + "\"}");
    }

    private static Map<String, String> servicio(String referencia, String upc) {
        return formulario("{\"idProducto\":9201,\"idServicio\":9201,\"telefono\":\"1111111111\",\"referencia\":\""
                + referencia + "\",\"montoPago\":345.50,\"upc\":\"" + upc + "\"}");
    }

    @Test
    @DisplayName("Recarga normal: código 01 con número de autorización válido")
    void recargaExitosa() {
        GestoPagoTxResultado r = parser.parsear(simulador.sendTx("Bearer x", recarga("5555555551", "TXA1")));
        assertTrue(r.esExitosa());
        assertTrue(r.confirmaAplicada(), "la autorización debe ser numérica y mayor a 0");
        assertNotNull(r.getIdTx());
    }

    @Test
    @DisplayName("Teléfono de rechazo del sandbox: código 02")
    void recargaRechazada() {
        GestoPagoTxResultado r = parser.parsear(simulador.sendTx("Bearer x", recarga(GestoPagoTransaccionClientSimulado.TELEFONO_RECHAZO, "TXA2")));
        assertEquals("02", r.getCodigo());
        assertFalse(r.esExitosa());
    }

    @Test
    @DisplayName("Teléfono de timeout del sandbox: 82 y luego confirmTx la aplica; un segundo confirmTx responde 70")
    void pendienteYConfirmacion() {
        Map<String, String> form = recarga(GestoPagoTransaccionClientSimulado.TELEFONO_PENDIENTE, "TXA3");
        assertTrue(parser.parsear(simulador.sendTx("Bearer x", form)).esTiempoDeEsperaAgotado());
        assertTrue(parser.parsear(simulador.confirmTx("Bearer x", form)).confirmaAplicada());
        assertEquals("70", parser.parsear(simulador.confirmTx("Bearer x", form)).getCodigo());
    }

    @Test
    @DisplayName("Pago de servicio: el sufijo de la referencia decide éxito, rechazo o pendiente")
    void pagoDeServicio() {
        GestoPagoTxResultado exito = parser.parsear(simulador.sendTx("Bearer x", servicio("123456781", "TXS1")));
        assertTrue(exito.confirmaAplicada());
        assertEquals(0, new BigDecimal("345.50").compareTo(exito.getMonto()));
        assertEquals("02", parser.parsear(simulador.sendTx("Bearer x", servicio("123456787", "TXS2"))).getCodigo());
        assertTrue(parser.parsear(simulador.sendTx("Bearer x", servicio("123456789", "TXS3"))).esTiempoDeEsperaAgotado());
    }

    @Test
    @DisplayName("verifyReference: terminada en 0 es inválida; otra es válida con saldo determinista")
    void verificacionDeReferencia() {
        GestoPagoVerificacionResultado invalida =
                parser.parsearVerificacion(simulador.verifyReference("Bearer x", servicio("123456780", "R1")));
        assertTrue(invalida.esReferenciaInvalida());

        GestoPagoVerificacionResultado valida =
                parser.parsearVerificacion(simulador.verifyReference("Bearer x", servicio("123456781", "R2")));
        assertTrue(valida.esValida());
        assertEquals(GestoPagoTransaccionClientSimulado.saldoPara("123456781"), valida.saldo());
        assertTrue(valida.saldo().compareTo(new BigDecimal("50.00")) >= 0);
    }

    @Test
    @DisplayName("Sin el parámetro signed el simulador responde como falla del proveedor")
    void sinSigned() {
        Map<String, String> vacio = Map.of();
        assertThrows(ExternalServiceException.class, () -> simulador.sendTx("Bearer x", vacio));
    }

    @Test
    @DisplayName("El token simulado tiene la forma de la respuesta de autenticación")
    void tokenSimulado() {
        GestoPagoAuthResponse r = new GestoPagoAuthClientSimulado().authenticate(83, "GPS83-TPV-17", "x");
        assertTrue(r.getToken().startsWith("simulado-"));
        assertEquals(200, r.getStatus());
    }

    @Test
    @DisplayName("El catálogo simulado es un XML válido de GestoPago con recargas, servicios y consultas")
    void catalogoSimulado() throws Exception {
        String xml = new ProductosClientSimulado().getProductListRaw();
        ResponseXml respuesta = (ResponseXml) JAXBContext.newInstance(ResponseXml.class).createUnmarshaller()
                .unmarshal(new StringReader(xml));
        assertEquals(1, respuesta.getMensaje().getCodigo());
        var productos = respuesta.getProductos().getProductos();
        assertTrue(productos.size() > 20);
        assertTrue(productos.stream().anyMatch(p -> p.getTipoFront() == 1));
        assertTrue(productos.stream().anyMatch(p -> p.getTipoFront() == 2));
        assertTrue(productos.stream().anyMatch(p -> p.getTipoFront() == 4));
    }
}
