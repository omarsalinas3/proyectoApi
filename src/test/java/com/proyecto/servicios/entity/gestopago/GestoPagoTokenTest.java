package com.proyecto.servicios.entity.gestopago;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Las fechas del token determinan su vigencia (un token por día): se fijan al crear y al actualizar el registro.
 */
@DisplayName("Pruebas Unitarias - GestoPagoToken (fechas de auditoría)")
class GestoPagoTokenTest {

    @Test
    @DisplayName("Al crear se fijan ambas fechas; al actualizar solo cambia la de actualización")
    void fechas() {
        GestoPagoToken token = new GestoPagoToken();
        assertTrue(token.getActivo(), "un token nuevo está activo por defecto");

        LocalDateTime antes = LocalDateTime.now().minusSeconds(1);
        token.onCreate();
        LocalDateTime creado = token.getFechaCreacion();
        assertTrue(creado.isAfter(antes));
        assertNotNull(token.getFechaActualizacion());

        token.setFechaActualizacion(LocalDateTime.of(2020, 1, 1, 0, 0));
        token.onUpdate();
        assertTrue(token.getFechaActualizacion().isAfter(antes));
        assertEquals(creado, token.getFechaCreacion());
    }
}
