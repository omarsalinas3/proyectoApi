package com.proyecto.servicios.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Motivo presentable de la respuesta de GestoPago")
class MensajeProveedorTest {

    @Test
    @DisplayName("La validación de origen (con la lista de IP permitidas) se resume sin exponer datos internos")
    void origenNoAutorizado() {
        String volcado = "{validationCompleted=false, codigoDispositivo=GPS83-TPV-17, IP=74.220.48.29, isValid=false, "
                + "validIPS=(83): , (83) [163.192.134.186],[44.205.98.58], message=Origen Valido, idDistribuidor=83}";
        String motivo = MensajeProveedor.limpiar(volcado);
        assertEquals(MensajeProveedor.ORIGEN_NO_AUTORIZADO, motivo);
        assertTrue(!motivo.contains("163.192") && !motivo.contains("GPS83"));
    }

    @Test
    @DisplayName("Un objeto con message= muestra solo ese texto; sin él, un motivo genérico")
    void objetoConMensaje() {
        assertEquals("Servicio no asignado", MensajeProveedor.limpiar("{codigo=44, message=Servicio no asignado}"));
        assertEquals(MensajeProveedor.SIN_DESCRIPCION, MensajeProveedor.limpiar("{codigo=44}"));
    }

    @Test
    @DisplayName("El texto normal se compacta y se recorta a un largo presentable")
    void textoNormal() {
        assertEquals("Servicio no asignado", MensajeProveedor.limpiar("  Servicio   no\n asignado "));
        String largo = MensajeProveedor.limpiar("x".repeat(400));
        assertEquals(MensajeProveedor.MAXIMO, largo.length());
        assertTrue(largo.endsWith("…"));
        assertNull(MensajeProveedor.limpiar("   "));
        assertNull(MensajeProveedor.limpiar(null));
    }
}
