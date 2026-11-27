package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.client.ProductosClient;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.enums.CodigoRespuestaEnum;
import com.proyecto.servicios.exception.ExternalServiceAuthException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ExternalServiceTimeoutException;
import com.proyecto.servicios.mapper.ProductoMapper;
import com.proyecto.servicios.model.producto.dto.ProductoItemDTO;
import com.proyecto.servicios.model.producto.request.ProductoConsultaRequest;
import com.proyecto.servicios.model.producto.response.ProductoAgrupadoResponse;
import com.proyecto.servicios.model.producto.response.ProductoListResponse;
import com.proyecto.servicios.model.producto.xml.ResponseXml;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.service.ProductoService;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import com.proyecto.servicios.util.OcultadorDatosSensibles;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.ValidationEvent;
import jakarta.xml.bind.ValidationEventLocator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.io.StringReader;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Implementación robusta del servicio de productos integrando:
 * <ul>
 *   <li>Parseo con JAXB y diagnóstico de línea exacta ante errores XML.</li>
 *   <li>Mapeo estructurado de datos vía MapStruct.</li>
 *   <li>Estrategia de resiliencia escalonada: API ➔ Redis ➔ PostgreSQL.</li>
 *   <li>Procesamiento funcional y agrupación por {@code tipoFront} con {@link Stream} y {@link Predicate}.</li>
 * </ul>
 *
 * @author Equipo de Desarrollo
 * @version 2.0
 */
@Service
@Slf4j
public class ProductoServiceImpl implements ProductoService {

    /** Código con el que GestoPago confirma la operación ("01" en su XML). */
    private static final int CODIGO_EXITO_GESTOPAGO = 1;

    private final ProductosClient productosClient;
    private final EnriquecedorCatalogo enriquecedor;
    private final ProductoMapper productoMapper;
    private final ProductoCatalogoRepository productoCatalogoRepository;
    private final RedisTemplate<String, Object> redisTemplate;

    @Value("${catalogo.redis.key:catalogo:productos}")
    private String redisCatalogKey;

    @Value("${catalogo.redis.ttl-hours:24}")
    private long redisTtlHours;

    @Value("${catalogo.gestopago.intervalo-minimo-horas:12}")
    private long intervaloMinimoHoras;

    private final Object candadoConsultaRemota = new Object();
    private volatile LocalDateTime ultimaConsultaRemota;

    @Autowired
    public ProductoServiceImpl(
            ProductosClient productosClient,
            EnriquecedorCatalogo enriquecedor,
            ProductoMapper productoMapper,
            @Autowired(required = false) ProductoCatalogoRepository productoCatalogoRepository,
            @Autowired(required = false) RedisTemplate<String, Object> redisTemplate) {
        this.productosClient = productosClient;
        this.enriquecedor = enriquecedor;
        this.productoMapper = productoMapper;
        this.productoCatalogoRepository = productoCatalogoRepository;
        this.redisTemplate = redisTemplate;
    }

    /**
     * Predicado funcional para evaluar si un producto corresponde a un {@code tipoFront} determinado.
     *
     * @param tipoFront identificador de presentación esperado.
     * @return {@link Predicate} evaluador.
     */
    public static Predicate<ProductoItemDTO> esTipoFront(Integer tipoFront) {
        return p -> p != null && Objects.equals(p.getTipoFront(), tipoFront);
    }

    public static final Predicate<ProductoItemDTO> ES_TIPO_FRONT_1 = esTipoFront(1);
    public static final Predicate<ProductoItemDTO> ES_TIPO_FRONT_2 = esTipoFront(2);
    public static final Predicate<ProductoItemDTO> ES_TIPO_FRONT_3 = esTipoFront(3);

    /**
     * Devuelve el catálogo consultando a GestoPago como máximo una vez por intervalo.
     *
     * <p>GestoPago bloquea la IP si {@code getProductList.do} se llama más de 3 veces al día, así que dentro del
     * intervalo se responde desde Redis o PostgreSQL. La consulta remota se serializa para que varias peticiones
     * simultáneas con el catálogo vencido no generen varias llamadas.</p>
     */
    @Override
    public ProductoListResponse consultarListaProductos() {
        ProductoListResponse catalogo = obtenerCatalogo();
        enriquecedor.enriquecer(catalogo.getProductos());
        return catalogo;
    }

    private ProductoListResponse obtenerCatalogo() {
        ProductoListResponse local = catalogoLocalVigente();
        if (local != null) {
            return local;
        }
        synchronized (candadoConsultaRemota) {
            // Otra petición pudo haber actualizado el catálogo mientras esta esperaba
            local = catalogoLocalVigente();
            return local != null ? local : consultarServicioRemoto();
        }
    }

    private ProductoListResponse catalogoLocalVigente() {
        LocalDateTime limite = LocalDateTime.now(ZoneId.systemDefault()).minusHours(intervaloMinimoHoras);
        // Un intento fallido también cuenta: GestoPago lo contabiliza igual aunque no haya respondido
        boolean consultaRemotaReciente = ultimaConsultaRemota != null && ultimaConsultaRemota.isAfter(limite);
        LocalDateTime ultimaActualizacion = ultimaActualizacionEnBaseDeDatos();
        boolean baseDeDatosVigente = ultimaActualizacion != null && ultimaActualizacion.isAfter(limite);
        if (!consultaRemotaReciente && !baseDeDatosVigente) {
            return null;
        }
        ProductoListResponse local = leerDesdeRedis();
        if (local == null) {
            local = leerDesdeBaseDeDatos();
        }
        if (local == null) {
            LocalDateTime siguiente = (ultimaConsultaRemota != null ? ultimaConsultaRemota : LocalDateTime.now(ZoneId.systemDefault()))
                    .plusHours(intervaloMinimoHoras);
            throw new ExternalServiceException(String.format("El catálogo no está disponible por ahora; GestoPago se "
                    + "volverá a consultar después de %s para no exceder su límite de consultas diarias", siguiente), 503);
        }
        log.info("Catálogo atendido desde {} (GestoPago se consulta como máximo cada {} h)", local.getOrigenDatos(),
                intervaloMinimoHoras);
        return local;
    }

    private LocalDateTime ultimaActualizacionEnBaseDeDatos() {
        try {
            return productoCatalogoRepository != null ? productoCatalogoRepository.findUltimaActualizacion() : null;
        } catch (Exception ex) {
            log.warn("No fue posible revisar la vigencia del catálogo en PostgreSQL: {}", ex.getMessage());
            return null;
        }
    }

    private ProductoListResponse consultarServicioRemoto() {
        long tiempoInicio = System.currentTimeMillis();
        ultimaConsultaRemota = LocalDateTime.now(ZoneId.systemDefault());
        log.info("Iniciando consulta resiliente de catálogo de productos");

        try {
            // 1. Intentar consumir el servicio remoto externo
            String rawResponse = productosClient.getProductListRaw();
            long tiempoTotal = System.currentTimeMillis() - tiempoInicio;

            if (rawResponse == null || rawResponse.isBlank()) {
                // Lo atiende el catch general: así el respaldo (Redis → PostgreSQL) se intenta una sola vez
                throw new ExternalServiceException(String.format(
                        "Servicio remoto retornó contenido vacío tras %d ms", tiempoTotal), 502);
            }

            // 2. Parsear respuesta XML con JAXB (ya trae origen SERVICIO_EXTERNO y fecha de consulta)
            ProductoListResponse response = parsearRespuesta(rawResponse);

            log.info("Consumo de servicio externo exitoso en {} ms. Total de productos: {}",
                    tiempoTotal, response.getProductos().size());

            // 3. Persistir en Redis y en PostgreSQL en modo resiliente
            guardarEnRedis(response);
            guardarEnBaseDeDatos(response.getProductos());

            return response;

        } catch (ExternalServiceAuthException ex) {
            log.error("Fallo de autenticación con el servicio remoto: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.warn("Fallo al consultar servicio remoto ({}: {}). Activando fallback escalonado...",
                    ex.getClass().getSimpleName(), OcultadorDatosSensibles.ocultar(ex.getMessage()));
            return obtenerDesdeFallback(ex);
        }
    }

    @Override
    public ProductoAgrupadoResponse obtenerProductosAgrupadosPorTipoFront() {
        ProductoListResponse catalogo = consultarListaProductos();
        // Todas las fuentes (GestoPago, Redis y PostgreSQL) entregan la lista y el código de respuesta informados
        List<ProductoItemDTO> productos = catalogo.getProductos();

        // 1. Filtrado funcional usando Streams y Predicates específicos
        List<ProductoItemDTO> grupoFront1 = productos.stream().filter(ES_TIPO_FRONT_1).toList();
        List<ProductoItemDTO> grupoFront2 = productos.stream().filter(ES_TIPO_FRONT_2).toList();
        List<ProductoItemDTO> grupoFront3 = productos.stream().filter(ES_TIPO_FRONT_3).toList();

        // 2. Agrupación global con groupingBy sobre Stream
        Map<Integer, List<ProductoItemDTO>> grupos = productos.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(
                        p -> p.getTipoFront() != null ? p.getTipoFront() : 0,
                        Collectors.toList()
                ));

        // Asegurar que las llaves 1, 2 y 3 siempre existan en el mapa de salida
        grupos.putIfAbsent(1, grupoFront1);
        grupos.putIfAbsent(2, grupoFront2);
        grupos.putIfAbsent(3, grupoFront3);

        // El codigoRespuesta del agrupado depende del origen del catálogo consultado
        CodigoRespuestaEnum codigoRespuesta = catalogo.getCodigoRespuesta();

        return ProductoAgrupadoResponse.builder()
                .codigoRespuesta(codigoRespuesta)
                .codigo(codigoRespuesta.getCodigo())
                .mensaje("Productos agrupados exitosamente por tipoFront")
                .origenDatos(catalogo.getOrigenDatos())
                .totalRegistros((long) productos.size())
                .fechaConsulta(LocalDateTime.now(ZoneId.systemDefault()))
                .grupos(grupos)
                .build();
    }

    /**
     * GestoPago documenta el catálogo únicamente en XML; cualquier otro formato se trata como respuesta inválida.
     */
    private ProductoListResponse parsearRespuesta(String rawBody) {
        String trimmed = rawBody.trim();
        if (!trimmed.startsWith("<")) {
            throw new ExternalServiceException("El servicio remoto no respondió el catálogo en formato XML", 502);
        }
        return parsearXml(trimmed);
    }

    /**
     * Parsea la respuesta XML de PuntoRed / GestoPago utilizando JAXB,
     * detectando la línea y columna exacta ante cualquier error de sintaxis y preservando la causa raíz.
     */
    private ProductoListResponse parsearXml(String xml) {
        StringBuilder errorUbicacion = new StringBuilder();
        try {
            String sanitizedXml = sanitizarXml(xml);
            JAXBContext context = JAXBContext.newInstance(ResponseXml.class);
            Unmarshaller unmarshaller = context.createUnmarshaller();

            unmarshaller.setEventHandler((ValidationEvent event) -> {
                if (event.getSeverity() >= ValidationEvent.WARNING) {
                    ValidationEventLocator locator = event.getLocator();
                    int linea = (locator != null) ? locator.getLineNumber() : -1;
                    int columna = (locator != null) ? locator.getColumnNumber() : -1;
                    errorUbicacion.append(String.format("[Línea %d, Columna %d: %s] ", linea, columna, event.getMessage()));
                }
                return true;
            });

            // unmarshal nunca devuelve null: entrega el objeto o lanza JAXBException
            ResponseXml responseXml = (ResponseXml) unmarshaller.unmarshal(new StringReader(sanitizedXml));

            String mensaje = "Operacion realizada con exito";
            if (responseXml.getMensaje() != null) {
                validarCodigoGestoPago(responseXml.getMensaje().getCodigo());
                if (responseXml.getMensaje().getTexto() != null && !responseXml.getMensaje().getTexto().isBlank()) {
                    mensaje = responseXml.getMensaje().getTexto();
                }
            }

            List<ProductoItemDTO> productos = Collections.emptyList();
            if (responseXml.getProductos() != null && responseXml.getProductos().getProductos() != null) {
                productos = productoMapper.xmlListToDtoList(responseXml.getProductos().getProductos());
            }

            return ProductoListResponse.builder()
                    .codigoRespuesta(CodigoRespuestaEnum.EXITO)
                    .codigo(CodigoRespuestaEnum.EXITO.getCodigo())
                    .mensaje(mensaje)
                    .totalRegistros((long) productos.size())
                    .fechaConsulta(LocalDateTime.now(ZoneId.systemDefault()))
                    .origenDatos("SERVICIO_EXTERNO")
                    .productos(productos)
                    .build();

        } catch (JAXBException ex) {
            String detalle = errorUbicacion.length() > 0 ? " Ubicación del error: " + errorUbicacion : "";
            log.error("Error al procesar XML con JAXB.{}: {}", detalle, ex.getMessage(), ex);
            throw new ExternalServiceException("Error en formato XML del servicio remoto." + detalle, ex, 502);
        } catch (ExternalServiceException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Error inesperado al parsear XML: {}", ex.getMessage(), ex);
            throw new ExternalServiceException("Error inesperado al procesar XML del servicio remoto: " + ex.getMessage(), ex, 502);
        }
    }

    /**
     * Un código distinto de éxito significa que GestoPago no entregó el catálogo: se lanza la excepción para que
     * se responda con la copia local en lugar de reportar como exitoso un catálogo vacío.
     */
    private void validarCodigoGestoPago(Integer codigo) {
        if (codigo != null && codigo != CODIGO_EXITO_GESTOPAGO) {
            throw new ExternalServiceException(
                    String.format("GestoPago respondió el catálogo con el código de error %d", codigo), 502);
        }
    }

    private String sanitizarXml(String xml) {
        return xml.replaceAll("&(?!(amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)", "&amp;");
    }

    // ===================================================================
    // CONSULTA DESDE CACHÉ (POST: REDIS → POSTGRESQL)
    // ===================================================================

    @Override
    public ProductoListResponse consultarDesdeCacheOBaseDeDatos(ProductoConsultaRequest request) {
        log.info("[POST] Iniciando consulta de catálogo exclusivamente desde caché (Redis → PostgreSQL)");

        // 1. Intentar leer desde Redis (primera capa de caché)
        ProductoListResponse resultado = leerDesdeRedis();

        // 2. Si Redis no tiene datos, consultar PostgreSQL (segunda capa)
        if (resultado == null) {
            log.info("[POST] Redis vacío o no disponible. Consultando PostgreSQL como segunda capa...");
            resultado = leerDesdeBaseDeDatos();
        }

        // 3. Si ambas fuentes están vacías, devolver respuesta vacía
        if (resultado == null) {
            log.warn("[POST] No se encontraron datos en Redis ni en PostgreSQL. Devolviendo catálogo vacío.");
            return ProductoListResponse.builder()
                    .codigoRespuesta(CodigoRespuestaEnum.SIN_DATOS_EN_CACHE)
                    .codigo(CodigoRespuestaEnum.SIN_DATOS_EN_CACHE.getCodigo())
                    .mensaje(CodigoRespuestaEnum.SIN_DATOS_EN_CACHE.getDescripcion())
                    .totalRegistros(0L)
                    .fechaConsulta(LocalDateTime.now(ZoneId.systemDefault()))
                    .origenDatos("SIN_DATOS")
                    .productos(Collections.emptyList())
                    .build();
        }

        // 4. Aplicar filtros opcionales con Streams y Predicates (Redis y PostgreSQL solo devuelven listas con datos)
        List<ProductoItemDTO> productos = aplicarFiltros(enriquecedor.enriquecer(resultado.getProductos()), request);

        log.info("[POST] Catálogo entregado desde {}. Total tras filtros: {} productos",
                resultado.getOrigenDatos(), productos.size());

        CodigoRespuestaEnum codResp = resultado.getCodigoRespuesta();

        return ProductoListResponse.builder()
                .codigoRespuesta(codResp)
                .codigo(codResp.getCodigo())
                .mensaje(resultado.getMensaje())
                .totalRegistros((long) productos.size())
                .fechaConsulta(LocalDateTime.now(ZoneId.systemDefault()))
                .origenDatos(resultado.getOrigenDatos())
                .productos(productos)
                .build();
    }

    /**
     * Intenta recuperar el catálogo desde Redis.
     *
     * @return {@link ProductoListResponse} si existe en caché, {@code null} si Redis está vacío o no disponible.
     */
    private ProductoListResponse leerDesdeRedis() {
        try {
            if (redisTemplate == null) return null;
            Object cached = redisTemplate.opsForValue().get(redisCatalogKey);
            if (cached instanceof ProductoListResponse cachedResp
                    && cachedResp.getProductos() != null
                    && !cachedResp.getProductos().isEmpty()) {
                log.info("Catálogo encontrado en CACHE REDIS. Total: {} productos",
                        cachedResp.getProductos().size());
                cachedResp.setCodigoRespuesta(CodigoRespuestaEnum.DATOS_DESDE_CACHE);
                cachedResp.setCodigo(CodigoRespuestaEnum.DATOS_DESDE_CACHE.getCodigo());
                cachedResp.setOrigenDatos("CACHE_REDIS");
                return cachedResp;
            }
            log.debug("Redis consultado pero no hay datos disponibles con llave '{}'", redisCatalogKey);
        } catch (Exception ex) {
            log.warn("Error al leer de Redis (se continúa con PostgreSQL): {}", ex.getMessage());
        }
        return null;
    }

    /**
     * Intenta recuperar el catálogo desde PostgreSQL.
     *
     * @return {@link ProductoListResponse} si hay datos en BD, {@code null} si la tabla está vacía.
     */
    private ProductoListResponse leerDesdeBaseDeDatos() {
        try {
            if (productoCatalogoRepository == null) return null;
            List<ProductoCatalogoEntity> entidades = productoCatalogoRepository.findAll();
            if (!entidades.isEmpty()) {
                List<ProductoItemDTO> dtos = productoMapper.entityListToDtoList(entidades);
                log.info("Catálogo recuperado desde BASE DE DATOS PostgreSQL. Total: {} productos", dtos.size());
                return ProductoListResponse.builder()
                        .codigoRespuesta(CodigoRespuestaEnum.DATOS_DESDE_BASE_DE_DATOS)
                        .codigo(CodigoRespuestaEnum.DATOS_DESDE_BASE_DE_DATOS.getCodigo())
                        .mensaje(CodigoRespuestaEnum.DATOS_DESDE_BASE_DE_DATOS.getDescripcion())
                        .totalRegistros((long) dtos.size())
                        .fechaConsulta(LocalDateTime.now(ZoneId.systemDefault()))
                        .origenDatos("BASE_DE_DATOS")
                        .productos(dtos)
                        .build();
            }
            log.debug("PostgreSQL consultado pero la tabla de catálogo está vacía.");
        } catch (Exception ex) {
            log.error("Error al leer de PostgreSQL: {}", ex.getMessage());
        }
        return null;
    }

    /**
     * Aplica los filtros opcionales del request sobre la lista de productos.
     *
     * @param productos lista fuente completa.
     * @param request   filtros a aplicar (pueden ser {@code null}).
     * @return lista filtrada.
     */
    private List<ProductoItemDTO> aplicarFiltros(List<ProductoItemDTO> productos, ProductoConsultaRequest request) {
        if (request == null) {
            return productos;
        }

        Predicate<ProductoItemDTO> filtro = p -> true; // Predicado inicial que acepta cualquier producto

        if (request.getTipoFront() != null) {
            filtro = filtro.and(esTipoFront(request.getTipoFront()));
            log.debug("[POST] Filtro aplicado: tipoFront={}", request.getTipoFront());
        }

        if (request.getServicio() != null && !request.getServicio().isBlank()) {
            String keyword = request.getServicio().trim().toLowerCase();
            filtro = filtro.and(p -> p.getServicio() != null && p.getServicio().toLowerCase().contains(keyword));
            log.debug("[POST] Filtro aplicado: servicio contiene '{}'", keyword);
        }

        if (request.getProducto() != null && !request.getProducto().isBlank()) {
            String keyword = request.getProducto().trim().toLowerCase();
            filtro = filtro.and(p -> p.getProducto() != null && p.getProducto().toLowerCase().contains(keyword));
            log.debug("[POST] Filtro aplicado: producto contiene '{}'", keyword);
        }

        final Predicate<ProductoItemDTO> filtroFinal = filtro;
        return productos.stream()
                .filter(Objects::nonNull)
                .filter(filtroFinal)
                .toList();
    }

    // ===================================================================
    // ESTRATEGIA DE CACHÉ Y PERSISTENCIA (REDIS & POSTGRESQL)
    // ===================================================================

    private void guardarEnRedis(ProductoListResponse response) {
        try {
            if (redisTemplate != null) {
                redisTemplate.opsForValue().set(redisCatalogKey, response, Duration.ofHours(redisTtlHours));
                log.info("Catálogo de {} productos almacenado exitosamente en caché Redis (TTL: {}h)",
                        response.getProductos().size(), redisTtlHours);
            }
        } catch (Exception ex) {
            log.warn("No fue posible guardar en Redis (operando sin interrupción): {}", ex.getMessage());
        }
    }

    private void guardarEnBaseDeDatos(List<ProductoItemDTO> productos) {
        try {
            if (productoCatalogoRepository != null && !productos.isEmpty()) {
                List<ProductoCatalogoEntity> entidades = productoMapper.dtoListToEntityList(productos);
                productoCatalogoRepository.saveAll(entidades);
                log.info("Catálogo de {} productos respaldado exitosamente en PostgreSQL (tabla productos_catalogo)", entidades.size());
            }
        } catch (Exception ex) {
            log.warn("No fue posible guardar respaldo en PostgreSQL: {}", ex.getMessage());
        }
    }

    // ===================================================================
    // ESTRATEGIA DE FALLBACK CON ENUM DE CÓDIGOS
    // ===================================================================

    /**
     * Respaldo cuando GestoPago no entrega el catálogo: primero Redis y luego PostgreSQL. Sin copia local se propaga
     * el timeout tal cual (504) o un 502 con la causa original.
     */
    private ProductoListResponse obtenerDesdeFallback(Exception causaOriginal) {
        ProductoListResponse respaldo = leerDesdeRedis();
        if (respaldo == null) {
            respaldo = leerDesdeBaseDeDatos();
        }
        if (respaldo != null) {
            log.info("Catálogo atendido desde {} (modo fallback)", respaldo.getOrigenDatos());
            return respaldo;
        }
        if (causaOriginal instanceof ExternalServiceTimeoutException timeoutEx) {
            throw timeoutEx;
        }
        throw new ExternalServiceException("Servicio externo no disponible y no se encontraron datos en caché/BD: "
                + causaOriginal.getMessage(), causaOriginal, 502);
    }

    @Override
    public ProductoListResponse consultarProductosParaFrontend() {
        log.info("Consultando productos ordenados ascendentemente para el frontend");
        ProductoListResponse response = consultarListaProductos();
        List<ProductoItemDTO> ordenados = new ArrayList<>(response.getProductos());
        ordenados.sort(java.util.Comparator.comparing(
                p -> p.getProducto() != null ? p.getProducto() : "",
                String.CASE_INSENSITIVE_ORDER
        ));
        response.setProductos(ordenados);
        response.setMensaje("Catálogo para frontend ordenado ascendentemente");
        return response;
    }
}
