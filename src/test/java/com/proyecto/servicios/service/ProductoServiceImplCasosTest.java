package com.proyecto.servicios.service;

import com.proyecto.servicios.client.ProductosClient;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ExternalServiceTimeoutException;
import com.proyecto.servicios.mapper.ProductoMapper;
import com.proyecto.servicios.model.producto.dto.ProductoItemDTO;
import com.proyecto.servicios.model.producto.request.ProductoConsultaRequest;
import com.proyecto.servicios.model.producto.response.ProductoAgrupadoResponse;
import com.proyecto.servicios.model.producto.response.ProductoListResponse;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.service.Impl.ProductoServiceImpl;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Casos de {@link ProductoServiceImpl} que no cubre {@link ProductoServiceImplTest}: la consulta POST que solo lee
 * Redis/PostgreSQL con sus filtros, el orden para el frontend, respuestas vacías o sin nodos opcionales y los fallos
 * de Redis y PostgreSQL (que nunca deben interrumpir el catálogo).
 */
@DisplayName("Pruebas Unitarias - ProductoServiceImpl (caché, filtros y fallos de infraestructura)")
class ProductoServiceImplCasosTest {

    private static final String LLAVE = "catalogo:productos";

    private final ProductosClient productosClient = mock(ProductosClient.class);
    private final ProductoCatalogoRepository repositorio = mock(ProductoCatalogoRepository.class);
    @SuppressWarnings("unchecked")
    private final RedisTemplate<String, Object> redis = mock(RedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, Object> valores = mock(ValueOperations.class);
    private final ProductoMapper mapper = Mappers.getMapper(ProductoMapper.class);

    private ProductoServiceImpl servicio;

    @BeforeEach
    void setUp() {
        servicio = crear(repositorio, redis);
        when(redis.opsForValue()).thenReturn(valores);
    }

    private ProductoServiceImpl crear(ProductoCatalogoRepository repo, RedisTemplate<String, Object> plantilla) {
        ProductoServiceImpl s = new ProductoServiceImpl(productosClient, new EnriquecedorCatalogo("https://img.test"),
                mapper, repo, plantilla);
        ReflectionTestUtils.setField(s, "redisCatalogKey", LLAVE);
        ReflectionTestUtils.setField(s, "redisTtlHours", 24L);
        ReflectionTestUtils.setField(s, "intervaloMinimoHoras", 12L);
        return s;
    }

    private static ProductoItemDTO dto(long id, Integer tipoFront, String servicio, String producto) {
        return ProductoItemDTO.builder().idProducto(id).idServicio((int) id).tipoFront(tipoFront)
                .servicio(servicio).producto(producto).precio(BigDecimal.TEN).build();
    }

    private static ProductoListResponse enCache(ProductoItemDTO... productos) {
        return ProductoListResponse.builder().mensaje("en caché").productos(new ArrayList<>(List.of(productos))).build();
    }

    private static ProductoCatalogoEntity entidad(long id, Integer tipoFront, String producto) {
        return ProductoCatalogoEntity.builder().idProducto(id).idServicio((int) id).tipoFront(tipoFront)
                .producto(producto).servicio("Servicio " + id).fechaActualizacion(LocalDateTime.now()).build();
    }

    private static String xml(String mensaje, String productos) {
        return "<RESPONSE>" + mensaje + productos + "</RESPONSE>";
    }

    private static final String PRODUCTOS_XML = "<PRODUCTOS>"
            + "<producto servicio='Telcel' producto='zeta' idServicio='1' idProducto='10' tipoFront='1' precio='10'/>"
            + "<producto servicio='CFE' producto='Alfa' idServicio='2' idProducto='20' precio='0'/>"
            + "<producto servicio='Izzi' producto='beta' idServicio='3' idProducto='30' tipoFront='2' precio='0'/>"
            + "</PRODUCTOS>";

    @Nested
    @DisplayName("POST: consulta solo desde Redis → PostgreSQL")
    class ConsultaDesdeCache {

        @Test
        @DisplayName("Redis con datos: aplica los filtros combinados (tipoFront, servicio y producto, sin distinguir mayúsculas)")
        void redisConFiltros() {
            when(valores.get(LLAVE)).thenReturn(enCache(
                    dto(1, 1, "Telcel", "Recarga Telcel $50"),
                    dto(2, 1, "Telcel", "Paquete Internet"),
                    dto(3, 2, "Telcel", "Recarga Telcel Plan"),
                    dto(4, 1, "AT&T", "Recarga AT&T $50")));
            ProductoConsultaRequest filtros = ProductoConsultaRequest.builder()
                    .tipoFront(1).servicio("  telCEL ").producto("RECARGA").build();

            ProductoListResponse r = servicio.consultarDesdeCacheOBaseDeDatos(filtros);

            assertEquals("CACHE_REDIS", r.getOrigenDatos());
            assertEquals(CodigoRespuestaEnum.DATOS_DESDE_CACHE, r.getCodigoRespuesta());
            assertEquals(List.of(1L), r.getProductos().stream().map(ProductoItemDTO::getIdProducto).toList());
            assertEquals(1L, r.getTotalRegistros());
            assertEquals("https://img.test/servicios/1.png", r.getProductos().get(0).getLogoUrl());
            verifyNoInteractions(productosClient);
            verify(repositorio, never()).findAll();
        }

        @Test
        @DisplayName("Filtros en blanco se ignoran; un producto sin nombre de servicio/producto no coincide con el texto")
        void filtrosEnBlancoYCamposNulos() {
            when(valores.get(LLAVE)).thenReturn(enCache(dto(1, 1, null, null), dto(2, 3, "CFE", "Luz")));

            ProductoListResponse todos = servicio.consultarDesdeCacheOBaseDeDatos(
                    ProductoConsultaRequest.builder().servicio(" ").producto("").build());
            assertEquals(2, todos.getProductos().size());

            ProductoListResponse porServicio = servicio.consultarDesdeCacheOBaseDeDatos(
                    ProductoConsultaRequest.builder().servicio("cfe").build());
            assertEquals(List.of(2L), porServicio.getProductos().stream().map(ProductoItemDTO::getIdProducto).toList());

            ProductoListResponse porProducto = servicio.consultarDesdeCacheOBaseDeDatos(
                    ProductoConsultaRequest.builder().producto("luz").build());
            assertEquals(List.of(2L), porProducto.getProductos().stream().map(ProductoItemDTO::getIdProducto).toList());
        }

        @Test
        @DisplayName("Redis sin datos útiles (otro tipo o lista vacía): responde PostgreSQL sin filtros")
        void redisInservibleUsaPostgres() {
            when(valores.get(LLAVE)).thenReturn("no es un catálogo", enCache());
            when(repositorio.findAll()).thenReturn(List.of(entidad(7, 2, "Agua")));

            ProductoListResponse primero = servicio.consultarDesdeCacheOBaseDeDatos(null);
            ProductoListResponse segundo = servicio.consultarDesdeCacheOBaseDeDatos(null);

            for (ProductoListResponse r : List.of(primero, segundo)) {
                assertEquals("BASE_DE_DATOS", r.getOrigenDatos());
                assertEquals(CodigoRespuestaEnum.DATOS_DESDE_BASE_DE_DATOS, r.getCodigoRespuesta());
                assertEquals(7L, r.getProductos().get(0).getIdProducto());
            }
        }

        @Test
        @DisplayName("Redis y PostgreSQL caídos: catálogo vacío con SIN_DATOS_EN_CACHE, sin llamar a GestoPago")
        void ambasFuentesFallan() {
            when(valores.get(LLAVE)).thenThrow(new RedisConnectionFailureException("redis caído"));
            when(repositorio.findAll()).thenThrow(new IllegalStateException("BD caída"));

            ProductoListResponse r = servicio.consultarDesdeCacheOBaseDeDatos(new ProductoConsultaRequest());

            assertEquals(CodigoRespuestaEnum.SIN_DATOS_EN_CACHE, r.getCodigoRespuesta());
            assertEquals("SIN_DATOS", r.getOrigenDatos());
            assertEquals(0L, r.getTotalRegistros());
            assertTrue(r.getProductos().isEmpty());
            verifyNoInteractions(productosClient);
        }

        @Test
        @DisplayName("Sin Redis ni repositorio configurados (perfil sin infraestructura) responde SIN_DATOS")
        void sinInfraestructura() {
            ProductoListResponse r = crear(null, null).consultarDesdeCacheOBaseDeDatos(null);

            assertEquals(CodigoRespuestaEnum.SIN_DATOS_EN_CACHE, r.getCodigoRespuesta());
        }

        @Test
        @DisplayName("Con la tabla vacía también responde SIN_DATOS")
        void tablaVacia() {
            when(repositorio.findAll()).thenReturn(Collections.emptyList());

            assertEquals("SIN_DATOS", servicio.consultarDesdeCacheOBaseDeDatos(null).getOrigenDatos());
        }
    }

    @Nested
    @DisplayName("GET: respuesta de GestoPago y persistencia")
    class ConsultaRemota {

        @Test
        @DisplayName("Respuesta vacía de GestoPago: usa la copia de Redis")
        void respuestaVaciaUsaRedis() {
            when(productosClient.getProductListRaw()).thenReturn("   ");
            when(valores.get(LLAVE)).thenReturn(enCache(dto(5, 1, "Telcel", "Recarga")));

            ProductoListResponse r = servicio.consultarListaProductos();

            assertEquals("CACHE_REDIS", r.getOrigenDatos());
            verify(valores, never()).set(anyString(), any(), any(Duration.class));
        }

        @Test
        @DisplayName("Respuesta nula y sin copia local: 502 que explica que el contenido llegó vacío")
        void respuestaNulaSinCopia() {
            when(productosClient.getProductListRaw()).thenReturn(null);
            when(repositorio.findAll()).thenReturn(Collections.emptyList());

            ExternalServiceException ex = assertThrows(ExternalServiceException.class, servicio::consultarListaProductos);

            assertEquals(502, ex.getStatusCode());
            assertTrue(ex.getMessage().contains("contenido vacío"), ex.getMessage());
            assertTrue(ex.getMessage().startsWith("Servicio externo no disponible"), ex.getMessage());
            // El respaldo se intenta una sola vez (antes se repetía al volver a capturar su propia excepción)
            verify(repositorio, times(1)).findAll();
            verify(valores, times(1)).get(LLAVE);
        }

        @Test
        @DisplayName("Timeout de GestoPago sin copia local: se propaga el mismo timeout (504), no un 502 genérico")
        void timeoutSinCopia() {
            ExternalServiceTimeoutException timeout = new ExternalServiceTimeoutException("sin respuesta");
            when(productosClient.getProductListRaw()).thenThrow(timeout);
            when(valores.get(LLAVE)).thenThrow(new RedisConnectionFailureException("redis caído"));
            when(repositorio.findAll()).thenThrow(new IllegalStateException("BD caída"));

            assertSame(timeout, assertThrows(ExternalServiceTimeoutException.class, servicio::consultarListaProductos));
        }

        @Test
        @DisplayName("XML sin MENSAJE ni PRODUCTOS: éxito con mensaje por defecto, lista vacía y sin respaldo en BD")
        void xmlMinimo() {
            when(productosClient.getProductListRaw()).thenReturn(xml("", ""));

            ProductoListResponse r = servicio.consultarListaProductos();

            assertEquals(CodigoRespuestaEnum.EXITO, r.getCodigoRespuesta());
            assertEquals("Operacion realizada con exito", r.getMensaje());
            assertTrue(r.getProductos().isEmpty());
            verify(repositorio, never()).saveAll(anyList());
            verify(valores).set(eq(LLAVE), any(ProductoListResponse.class), any(Duration.class));
        }

        @Test
        @DisplayName("MENSAJE con TEXTO en blanco y sin CODIGO: conserva el mensaje por defecto")
        void textoEnBlanco() {
            when(productosClient.getProductListRaw()).thenReturn(xml("<MENSAJE><TEXTO>  </TEXTO></MENSAJE>", PRODUCTOS_XML));

            ProductoListResponse r = servicio.consultarListaProductos();

            assertEquals("Operacion realizada con exito", r.getMensaje());
            assertEquals(3, r.getProductos().size());
        }

        @Test
        @DisplayName("Los '&' sueltos del proveedor se escapan antes de parsear (AT&T) sin romper las entidades válidas")
        void sanitizaAmpersand() {
            when(productosClient.getProductListRaw()).thenReturn(xml("<MENSAJE><CODIGO>01</CODIGO><TEXTO>ok &amp; listo</TEXTO></MENSAJE>",
                    "<PRODUCTOS><producto servicio='AT&T' producto='AT&T $50' idServicio='4' idProducto='40' tipoFront='1' precio='50'/></PRODUCTOS>"));

            ProductoListResponse r = servicio.consultarListaProductos();

            assertEquals("ok & listo", r.getMensaje());
            assertEquals("AT&T", r.getProductos().get(0).getServicio());
        }

        @Test
        @DisplayName("Si Redis y PostgreSQL fallan al guardar, el catálogo de GestoPago se entrega igual")
        void fallosAlGuardarNoInterrumpen() {
            when(productosClient.getProductListRaw()).thenReturn(xml("<MENSAJE><CODIGO>01</CODIGO></MENSAJE>", PRODUCTOS_XML));
            doThrow(new RedisConnectionFailureException("redis caído")).when(valores).set(anyString(), any(), any(Duration.class));
            when(repositorio.saveAll(anyList())).thenThrow(new IllegalStateException("BD caída"));
            when(repositorio.findUltimaActualizacion()).thenThrow(new IllegalStateException("BD caída"));

            ProductoListResponse r = servicio.consultarListaProductos();

            assertEquals("SERVICIO_EXTERNO", r.getOrigenDatos());
            assertEquals(3, r.getProductos().size());
        }

        @Test
        @DisplayName("Sin Redis ni repositorio: el catálogo remoto se entrega sin intentar persistirlo")
        void sinInfraestructura() {
            when(productosClient.getProductListRaw()).thenReturn(xml("", PRODUCTOS_XML));

            ProductoListResponse r = crear(null, null).consultarListaProductos();

            assertEquals(3, r.getProductos().size());
            verifyNoInteractions(redis, repositorio);
        }

        @Test
        @DisplayName("Un error inesperado del mapeo se reporta como 502 con la causa original")
        void errorInesperadoAlMapear() {
            ProductoMapper roto = mock(ProductoMapper.class);
            when(roto.xmlListToDtoList(anyList())).thenThrow(new IllegalArgumentException("dato raro"));
            ProductoServiceImpl s = new ProductoServiceImpl(productosClient, new EnriquecedorCatalogo("https://img.test"),
                    roto, null, null);
            ReflectionTestUtils.setField(s, "intervaloMinimoHoras", 12L);
            when(productosClient.getProductListRaw()).thenReturn(xml("", PRODUCTOS_XML));

            ExternalServiceException ex = assertThrows(ExternalServiceException.class, s::consultarListaProductos);

            assertEquals(502, ex.getStatusCode());
            assertTrue(ex.getMessage().contains("Servicio externo no disponible"), ex.getMessage());
            assertTrue(ex.getCause().getMessage().contains("dato raro"), ex.getCause().getMessage());
        }

        @Test
        @DisplayName("Fallback: si Redis falla se intenta PostgreSQL; si ambos fallan se reporta 502 con la causa")
        void fallbackConFallosDeInfraestructura() {
            when(productosClient.getProductListRaw()).thenThrow(new ExternalServiceException("caído", 503));
            when(valores.get(LLAVE)).thenThrow(new RedisConnectionFailureException("redis caído"));
            when(repositorio.findAll()).thenThrow(new IllegalStateException("BD caída"));

            ExternalServiceException ex = assertThrows(ExternalServiceException.class, servicio::consultarListaProductos);

            assertEquals(502, ex.getStatusCode());
            assertNotNull(ex.getCause());
        }
    }

    @Nested
    @DisplayName("Límite de consultas a GestoPago")
    class Intervalo {

        @Test
        @DisplayName("Dentro del intervalo tras una consulta remota se responde desde Redis")
        void segundaConsultaDesdeRedis() {
            when(productosClient.getProductListRaw()).thenReturn(xml("", PRODUCTOS_XML));
            servicio.consultarListaProductos();
            when(valores.get(LLAVE)).thenReturn(enCache(dto(9, 1, "Telcel", "Recarga")));

            ProductoListResponse r = servicio.consultarListaProductos();

            assertEquals("CACHE_REDIS", r.getOrigenDatos());
            verify(productosClient, times(1)).getProductListRaw();
        }

        @Test
        @DisplayName("Vencido el intervalo desde la última consulta remota, se vuelve a consultar a GestoPago")
        void intervaloVencido() {
            when(productosClient.getProductListRaw()).thenReturn(xml("", PRODUCTOS_XML));
            servicio.consultarListaProductos();
            ReflectionTestUtils.setField(servicio, "intervaloMinimoHoras", 0L);

            servicio.consultarListaProductos();

            verify(productosClient, times(2)).getProductListRaw();
        }

        @Test
        @DisplayName("Un catálogo en Redis sin lista de productos no se usa")
        void redisSinLista() {
            when(valores.get(LLAVE)).thenReturn(ProductoListResponse.builder().productos(null).build());
            when(repositorio.findAll()).thenReturn(List.of(entidad(1, 1, "Recarga")));

            assertEquals("BASE_DE_DATOS", servicio.consultarDesdeCacheOBaseDeDatos(null).getOrigenDatos());
        }

        @Test
        @DisplayName("Nodo PRODUCTOS vacío: catálogo exitoso sin productos")
        void productosVacio() {
            when(productosClient.getProductListRaw()).thenReturn(xml("<MENSAJE><CODIGO>01</CODIGO></MENSAJE>", "<PRODUCTOS/>"));

            assertTrue(servicio.consultarListaProductos().getProductos().isEmpty());
        }

        @Test
        @DisplayName("BD marcada como vigente pero sin filas ni Redis: 503 sin llamar a GestoPago")
        void bdVigenteSinFilas() {
            when(repositorio.findUltimaActualizacion()).thenReturn(LocalDateTime.now().minusMinutes(5));
            when(repositorio.findAll()).thenReturn(Collections.emptyList());

            ExternalServiceException ex = assertThrows(ExternalServiceException.class, servicio::consultarListaProductos);

            assertEquals(503, ex.getStatusCode());
            verifyNoInteractions(productosClient);
        }
    }

    @Nested
    @DisplayName("Vistas del catálogo")
    class Vistas {

        @Test
        @DisplayName("Para el frontend se ordena por nombre de producto sin distinguir mayúsculas (sin nombre va primero)")
        void ordenFrontend() {
            when(productosClient.getProductListRaw()).thenReturn(xml("", PRODUCTOS_XML
                    .replace("</PRODUCTOS>", "<producto servicio='X' idServicio='5' idProducto='50' precio='0'/></PRODUCTOS>")));

            ProductoListResponse r = servicio.consultarProductosParaFrontend();

            assertEquals(List.of(50L, 20L, 30L, 10L), r.getProductos().stream().map(ProductoItemDTO::getIdProducto).toList());
            assertEquals("Catálogo para frontend ordenado ascendentemente", r.getMensaje());
        }

        @Test
        @DisplayName("Agrupado: los productos sin tipoFront van al grupo 0 y los grupos 1, 2 y 3 siempre existen")
        void agrupadoConTipoNulo() {
            when(productosClient.getProductListRaw()).thenReturn(xml("", PRODUCTOS_XML));

            ProductoAgrupadoResponse r = servicio.obtenerProductosAgrupadosPorTipoFront();

            assertEquals(List.of(20L), r.getGrupos().get(0).stream().map(ProductoItemDTO::getIdProducto).toList());
            assertEquals(1, r.getGrupos().get(1).size());
            assertEquals(1, r.getGrupos().get(2).size());
            assertTrue(r.getGrupos().get(3).isEmpty());
            assertEquals(CodigoRespuestaEnum.EXITO, r.getCodigoRespuesta());
            assertEquals("SERVICIO_EXTERNO", r.getOrigenDatos());
        }
    }
}
