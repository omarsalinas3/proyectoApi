package com.proyecto.servicios.handler.transaccion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.ProductoNoDisponibleException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Reglas del armado de sendTx no cubiertas por {@link ArmadoPayloadHandlerTest}: configuración de la unidad, tipos
 * de producto no pagables, precios sin valor fijo, colisión de UPC y longitudes que GestoPago no acepta.
 */
@DisplayName("Pruebas Unitarias - ArmadoPayloadHandler (casos límite)")
class ArmadoPayloadHandlerCasosTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-26T18:00:00Z"), ZoneOffset.UTC);

    private final ProductoCatalogoRepository productos = mock(ProductoCatalogoRepository.class);
    private final TransaccionRepository transacciones = mock(TransaccionRepository.class);
    private final ArmadoPayloadHandler handler =
            new ArmadoPayloadHandler(productos, transacciones, new ObjectMapper(), RELOJ, "083", "America/Mexico_City");

    private static ProductoCatalogoEntity producto(Integer tipoFront, Integer tipoServicio, String nombre, String precio) {
        return ProductoCatalogoEntity.builder().idProducto(582L).idServicio(133).tipoFront(tipoFront)
                .idCatTipoServicio(tipoServicio).producto(nombre).precio(precio == null ? null : new BigDecimal(precio)).build();
    }

    private static ContextoTransaccion contexto(String telefono, String referencia, String monto) {
        TransaccionRequest request = TransaccionRequest.builder().numCuenta("4152000000000001").idServicio(133).idProducto(582L)
                .monto(new BigDecimal(monto)).telefono(telefono).referencia(referencia).codigo2fa("123456").build();
        return new ContextoTransaccion(request, new UsuarioAutenticado(1L, "ana", RolEnum.CLIENTE));
    }

    private void enCatalogo(ProductoCatalogoEntity p) {
        when(productos.findById(582L)).thenReturn(Optional.of(p));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"ab", "unidad-con-mas-de-25-caracteres"})
    @DisplayName("La unidad (sucursal) configurada debe tener entre 3 y 25 caracteres")
    void unidadInvalida(String unidad) {
        ObjectMapper om = new ObjectMapper();
        assertThrows(IllegalStateException.class,
                () -> new ArmadoPayloadHandler(productos, transacciones, om, RELOJ, unidad, "America/Mexico_City"));
    }

    @Test
    @DisplayName("El producto de consulta de referencia (tipoFront 4) no se puede pagar: se indica usar el de pago")
    void productoDeConsulta() {
        enCatalogo(producto(4, null, "Consulta CFE", null));
        ContextoTransaccion ctx = contexto("5555555551", null, "10");

        ProductoNoDisponibleException ex = assertThrows(ProductoNoDisponibleException.class, () -> handler.manejar(ctx));
        assertTrue(ex.getMessage().contains("producto de consulta"), ex.getMessage());
    }

    @Test
    @DisplayName("Otros tipos de operación (ej. cash-in) no se ofrecen; sin nombre se usa 'Producto <id>'")
    void tipoNoOfrecido() {
        enCatalogo(producto(9, null, null, null));
        ContextoTransaccion ctx = contexto("5555555551", null, "10");

        ProductoNoDisponibleException ex = assertThrows(ProductoNoDisponibleException.class, () -> handler.manejar(ctx));
        assertTrue(ex.getMessage().contains("\"Producto 582\""), ex.getMessage());
        assertTrue(ex.getMessage().contains("no se ofrece"), ex.getMessage());
    }

    @Test
    @DisplayName("Sin tipoFront y sin precio fijo (nulo o 0) se acepta cualquier monto como recarga")
    void sinTipoNiPrecio() {
        when(transacciones.existsByUpc(anyString())).thenReturn(false);
        enCatalogo(producto(null, null, "Tarjeta", null));
        ContextoTransaccion sinPrecio = contexto("5555555551", null, "37.5");
        handler.manejar(sinPrecio);
        assertEquals("5555555551", sinPrecio.getPayload().getTelefono());

        enCatalogo(producto(1, null, "Tarjeta", "0"));
        ContextoTransaccion precioCero = contexto("5555555551", null, "99");
        handler.manejar(precioCero);
        assertNull(precioCero.getPayload().getMontoPago());
    }

    @Test
    @DisplayName("Recarga sin teléfono (y sin tipo de servicio con teléfono fijo) se rechaza con el nombre del producto")
    void recargaSinTelefono() {
        enCatalogo(producto(1, 3, null, "10"));
        ContextoTransaccion ctx = contexto(" ", null, "10");

        ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class, () -> handler.manejar(ctx));
        assertTrue(ex.getMessage().contains("Producto 582"), ex.getMessage());
    }

    @Test
    @DisplayName("Tipos de servicio 10/11 envían el teléfono fijo '#1111111111' aunque no se capture")
    void telefonoFijoAlmohadilla() {
        when(transacciones.existsByUpc(anyString())).thenReturn(false);
        enCatalogo(producto(1, 11, "Servicio especial", null));
        ContextoTransaccion ctx = contexto(null, null, "10");

        handler.manejar(ctx);

        assertEquals("#1111111111", ctx.getPayload().getTelefono());
    }

    @Test
    @DisplayName("Si el UPC generado ya existe se genera otro hasta encontrar uno libre")
    void colisionDeUpc() {
        when(transacciones.existsByUpc(anyString())).thenReturn(true, true, false);
        enCatalogo(producto(1, null, "Recarga", "10"));
        ContextoTransaccion ctx = contexto("5555555551", null, "10");

        handler.manejar(ctx);

        verify(transacciones, times(3)).existsByUpc(anyString());
        assertTrue(ctx.getPayload().getUpc().matches("TX[0-9A-Z]{8}"));
    }

    @Test
    @DisplayName("Teléfono fuera de 10 a 20 caracteres o referencia de más de 100: GestoPago no lo aceptaría")
    void longitudesInvalidas() {
        when(transacciones.existsByUpc(anyString())).thenReturn(false);
        enCatalogo(producto(1, null, "Recarga", "10"));
        ContextoTransaccion corto = contexto("55512", null, "10");
        ContextoTransaccion largo = contexto("5".repeat(21), null, "10");
        ProductoNoDisponibleException telefono = assertThrows(ProductoNoDisponibleException.class, () -> handler.manejar(corto));
        assertTrue(telefono.getMessage().contains("telefono"), telefono.getMessage());
        ProductoNoDisponibleException telefonoLargo = assertThrows(ProductoNoDisponibleException.class, () -> handler.manejar(largo));
        assertTrue(telefonoLargo.getMessage().contains("entre 10 y 20"), telefonoLargo.getMessage());

        enCatalogo(producto(2, null, "Luz", null));
        ContextoTransaccion referenciaLarga = contexto(null, "1".repeat(101), "100");
        ProductoNoDisponibleException referencia = assertThrows(ProductoNoDisponibleException.class,
                () -> handler.manejar(referenciaLarga));
        assertTrue(referencia.getMessage().contains("referencia"), referencia.getMessage());
    }

    @Test
    @DisplayName("Si el payload no se puede serializar se reporta como error interno, sin enviar nada")
    void errorAlSerializar() throws Exception {
        ObjectMapper roto = mock(ObjectMapper.class);
        when(roto.writeValueAsString(any())).thenThrow(new JsonProcessingException("sin serializador") { });
        when(transacciones.existsByUpc(anyString())).thenReturn(false);
        enCatalogo(producto(1, null, "Recarga", "10"));
        ArmadoPayloadHandler conMapperRoto =
                new ArmadoPayloadHandler(productos, transacciones, roto, RELOJ, "083", "America/Mexico_City");
        ContextoTransaccion ctx = contexto("5555555551", null, "10");

        assertThrows(IllegalStateException.class, () -> conMapperRoto.manejar(ctx));
    }
}
