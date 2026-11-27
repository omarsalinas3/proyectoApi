package com.proyecto.servicios.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.model.cliente.request.LoginRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Las peticiones estrictas guardan los campos que no existen en el contrato para que la validación los rechace
 * (evita que un cliente envíe, por ejemplo, {@code rol} o {@code activo} esperando que se apliquen).
 */
@DisplayName("Pruebas Unitarias - RequestEstricto")
class RequestEstrictoTest {

    @Test
    @DisplayName("Jackson deja los campos desconocidos en camposNoPermitidos y no los serializa de vuelta")
    void camposDesconocidos() throws Exception {
        ObjectMapper om = new ObjectMapper();

        LoginRequest r = om.readValue("{\"username\":\"ana\",\"password\":\"x\",\"rol\":\"EJECUTIVO\"}", LoginRequest.class);

        assertEquals(Map.of("rol", "EJECUTIVO"), r.getCamposNoPermitidos());
        assertFalse(om.writeValueAsString(r).contains("camposNoPermitidos"));
    }
}
