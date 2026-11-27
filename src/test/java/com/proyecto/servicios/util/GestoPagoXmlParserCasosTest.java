package com.proyecto.servicios.util;

import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResultado;
import com.proyecto.servicios.model.gestopago.GestoPagoVerificacionResultado;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Respuestas de GestoPago con nodos faltantes o valores que no son números: nunca deben romper la lectura del CODIGO.
 */
@DisplayName("Pruebas Unitarias - GestoPagoXmlParser (valores no numéricos y nodos faltantes)")
class GestoPagoXmlParserCasosTest {

    private final GestoPagoXmlParser parser = new GestoPagoXmlParser();

    @Test
    @DisplayName("Respuesta nula: 502 de respuesta vacía")
    void respuestaNula() {
        ExternalServiceException ex = assertThrows(ExternalServiceException.class, () -> parser.parsear(null));
        assertEquals(502, ex.getStatusCode());
        assertThrows(ExternalServiceException.class, () -> parser.parsearVerificacion("  "));
    }

    @Test
    @DisplayName("Sin nodo MENSAJE: se informa que no trae CODIGO")
    void sinMensaje() {
        ExternalServiceException ex = assertThrows(ExternalServiceException.class,
                () -> parser.parsear("<RESPONSE><ID_TX>1</ID_TX></RESPONSE>"));
        assertTrue(ex.getMessage().contains("CODIGO"), ex.getMessage());
    }

    @Test
    @DisplayName("ID_TX, MONTO o SALDO no numéricos quedan nulos sin invalidar el resto")
    void valoresNoNumericos() {
        GestoPagoTxResultado r = parser.parsear("<RESPONSE><MENSAJE><CODIGO>01</CODIGO><ID_TX>abc</ID_TX></MENSAJE>"
                + "<MONTO>N/A</MONTO><SALDO>1,250.50</SALDO><NUM_AUTORIZACION>123</NUM_AUTORIZACION></RESPONSE>");

        assertEquals("01", r.getCodigo());
        assertNull(r.getIdTx());
        assertNull(r.getMonto());
        assertEquals(new BigDecimal("1250.50"), r.getSaldo());
        assertEquals("123", r.getNumAutorizacion());
    }

    @Test
    @DisplayName("ID_TX dentro de MENSAJE se usa cuando no viene en la raíz")
    void idTxEnMensaje() {
        GestoPagoTxResultado r = parser.parsear("<RESPONSE><MENSAJE><CODIGO>01</CODIGO><ID_TX>77</ID_TX></MENSAJE></RESPONSE>");

        assertEquals(77L, r.getIdTx());
    }

    @Test
    @DisplayName("Verificación: SALDO dentro de MENSAJE tiene prioridad; uno inválido queda nulo")
    void saldoDeVerificacion() {
        GestoPagoVerificacionResultado enMensaje = parser.parsearVerificacion(
                "<RESPONSE><MENSAJE><CODIGO>01</CODIGO><SALDO>10.5</SALDO></MENSAJE><SALDO>99</SALDO></RESPONSE>");
        GestoPagoVerificacionResultado invalido = parser.parsearVerificacion(
                "<RESPONSE><MENSAJE><CODIGO>01</CODIGO></MENSAJE><SALDO>sin saldo</SALDO></RESPONSE>");

        assertEquals(new BigDecimal("10.5"), enMensaje.saldo());
        assertNull(invalido.saldo());
    }
}
