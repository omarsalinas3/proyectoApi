package com.proyecto.servicios.util;

import com.proyecto.servicios.model.producto.dto.ProductoItemDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pruebas Unitarias - EnriquecedorCatalogo")
class EnriquecedorCatalogoTest {

    private final EnriquecedorCatalogo enriquecedor = new EnriquecedorCatalogo("https://img.test/gestopago/");

    private static ProductoItemDTO producto(long id, int servicio, int tipoFront, int categoria) {
        return ProductoItemDTO.builder().idProducto(id).idServicio(servicio).tipoFront(tipoFront).idCatTipoServicio(categoria).build();
    }

    @Test
    @DisplayName("Logotipo por idServicio, categoría por nombre y tipo de operación según tipoFront")
    void datosDePresentacion() {
        ProductoItemDTO recarga = producto(582, 133, 1, 2);

        enriquecedor.enriquecer(List.of(recarga));

        assertEquals("https://img.test/gestopago/servicios/133.png", recarga.getLogoUrl());
        assertEquals("Telcel", recarga.getCategoria());
        assertEquals("RECARGA", recarga.getTipoOperacion());
        assertNull(recarga.getImagenAyudaUrl(), "Una recarga no lleva referencia, no necesita imagen de ayuda");
        assertNull(recarga.getVerificacionEnLinea());
    }

    @Test
    @DisplayName("Un servicio con producto de consulta (tipoFront 4) admite verificación en línea")
    void servicioConConsulta() {
        ProductoItemDTO pago = producto(205, 108, 2, 5);
        ProductoItemDTO consulta = producto(272, 108, 4, 5);
        ProductoItemDTO otroServicio = producto(656, 187, 2, 15);

        enriquecedor.enriquecer(List.of(pago, consulta, otroServicio));

        assertTrue(pago.getVerificacionEnLinea());
        assertEquals(272L, pago.getIdProductoVerificacion());
        assertEquals("https://img.test/gestopago/referencias/108.jpg", pago.getImagenAyudaUrl());
        assertEquals("CONSULTA_REFERENCIA", consulta.getTipoOperacion());
        assertFalse(otroServicio.getVerificacionEnLinea());
        assertNull(otroServicio.getIdProductoVerificacion());
        assertEquals("Pago de derechos de agua", otroServicio.getCategoria());
    }

    @Test
    @DisplayName("Tipos que la plataforma no opera y categorías desconocidas")
    void tiposNoSoportados() {
        ProductoItemDTO cashIn = producto(1, 300, 30, 99);

        enriquecedor.enriquecer(List.of(cashIn));

        assertEquals("NO_DISPONIBLE", cashIn.getTipoOperacion());
        assertEquals("Otros servicios", cashIn.getCategoria());
    }

    @Test
    @DisplayName("Lista vacía o nula no falla")
    void listaVacia() {
        assertNull(enriquecedor.enriquecer(null));
        assertTrue(enriquecedor.enriquecer(List.of()).isEmpty());
    }
}
