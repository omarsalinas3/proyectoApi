package com.proyecto.servicios.service.Impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import com.proyecto.servicios.enums.TipoOperacionEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.CanalSeguroGestoPagoException;
import com.proyecto.servicios.exception.CifradoGestoPagoException;
import com.proyecto.servicios.exception.ExternalServiceAuthException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ExternalServiceTimeoutException;
import com.proyecto.servicios.exception.ProductoNoDisponibleException;
import com.proyecto.servicios.exception.ReferenciaInvalidaException;
import com.proyecto.servicios.exception.TokenGestoPagoException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.handler.transaccion.EnvioTransaccionHandler;
import com.proyecto.servicios.handler.transaccion.TokenHandler;
import com.proyecto.servicios.model.gestopago.GestoPagoVerificacionResultado;
import com.proyecto.servicios.model.referencia.request.VerificarReferenciaRequest;
import com.proyecto.servicios.model.referencia.response.VerificacionReferenciaResponse;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.VerificacionReferenciaRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import com.proyecto.servicios.service.ReferenciaService;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import com.proyecto.servicios.util.GestoPagoXmlParser;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Valida referencias de pago de servicios.
 *
 * <ul>
 *   <li>Siempre valida el formato (alfanumérico; solo dígitos cuando el servicio pide código de barras).</li>
 *   <li>Si el catálogo tiene para el servicio un producto de consulta ({@code tipoFront} 4), consume
 *   {@code verifyReference.do} con el payload cifrado y el token del día; GestoPago responde si la referencia es
 *   válida y su saldo pendiente.</li>
 *   <li>Cada verificación queda registrada con un folio. El pago del servicio exige ese folio, así que no se puede
 *   pagar una referencia que no se validó.</li>
 * </ul>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Service
public class ReferenciaServiceImpl implements ReferenciaService {

    private static final String TIPO_REFERENCIA_CODIGO_BARRAS = "c";

    private final ProductoCatalogoRepository productoRepository;
    private final VerificacionReferenciaRepository verificacionRepository;
    private final GestoPagoTransaccionClient cliente;
    private final GestoPagoCifrador cifrador;
    private final TokenHandler tokenHandler;
    private final GestoPagoXmlParser xmlParser;
    private final EnriquecedorCatalogo enriquecedor;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final long vigenciaMinutos;

    public ReferenciaServiceImpl(ProductoCatalogoRepository productoRepository,
                                 VerificacionReferenciaRepository verificacionRepository,
                                 GestoPagoTransaccionClient cliente,
                                 GestoPagoCifrador cifrador,
                                 TokenHandler tokenHandler,
                                 GestoPagoXmlParser xmlParser,
                                 EnriquecedorCatalogo enriquecedor,
                                 ObjectMapper objectMapper,
                                 Clock clock,
                                 @Value("${gestopago.referencia.vigencia-minutos:15}") long vigenciaMinutos) {
        this.productoRepository = productoRepository;
        this.verificacionRepository = verificacionRepository;
        this.cliente = cliente;
        this.cifrador = cifrador;
        this.tokenHandler = tokenHandler;
        this.xmlParser = xmlParser;
        this.enriquecedor = enriquecedor;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.vigenciaMinutos = vigenciaMinutos;
    }

    @Override
    public VerificacionReferenciaResponse verificar(VerificarReferenciaRequest request, UsuarioAutenticado usuario) {
        if (usuario.esEjecutivo() || usuario.clienteId() == null) {
            throw new AccesoDenegadoException("La validación de referencias es para clientes que van a pagar un servicio");
        }
        List<ProductoCatalogoEntity> delServicio = productoRepository.findByIdServicio(request.getIdServicio());
        ProductoCatalogoEntity elegido = delServicio.stream()
                .filter(p -> request.getIdProducto().equals(p.getIdProducto()))
                .findFirst()
                .orElseThrow(() -> new ProductoNoDisponibleException(String.format(
                        "El producto %d del servicio %d no existe en el catálogo; consulte GET /api/v1/productos",
                        request.getIdProducto(), request.getIdServicio())));

        TipoOperacionEnum tipo = TipoOperacionEnum.desde(elegido.getTipoFront());
        if (tipo != TipoOperacionEnum.PAGO_SERVICIO && tipo != TipoOperacionEnum.CONSULTA_REFERENCIA) {
            throw new ValidacionNegocioException(String.format(
                    "\"%s\" no se paga con referencia: es una recarga o un producto que esta plataforma no opera",
                    elegido.getProducto()));
        }
        ProductoCatalogoEntity pago = tipo == TipoOperacionEnum.PAGO_SERVICIO ? elegido : primero(delServicio, TipoOperacionEnum.PAGO_SERVICIO);
        ProductoCatalogoEntity consulta = tipo == TipoOperacionEnum.CONSULTA_REFERENCIA
                ? elegido : primero(delServicio, TipoOperacionEnum.CONSULTA_REFERENCIA);
        String referencia = request.getReferencia().trim();
        validarFormato(referencia, pago != null ? pago : elegido);

        OffsetDateTime ahora = OffsetDateTime.now(clock);
        VerificacionReferenciaEntity verificacion = VerificacionReferenciaEntity.builder()
                .folio(UUID.randomUUID().toString())
                .usuarioId(usuario.clienteId())
                .idServicio(request.getIdServicio())
                .idProductoPago(pago != null ? pago.getIdProducto() : null)
                .idProductoConsulta(consulta != null ? consulta.getIdProducto() : null)
                .referencia(referencia)
                .fechaCreacion(ahora)
                .expiraEn(ahora.plusMinutes(vigenciaMinutos))
                .build();

        if (consulta != null) {
            consultarGestoPago(verificacion, consulta);
        } else {
            verificacion.setValida(true);
            verificacion.setConsultadaEnLinea(false);
            verificacion.setMensajeRespuesta("Este servicio no ofrece consulta de referencia en línea; se validó el formato");
        }
        verificacionRepository.save(verificacion);
        log.info("Referencia del servicio {} {} (folio {}, en línea: {})", request.getIdServicio(),
                verificacion.isValida() ? "válida" : "rechazada", verificacion.getFolio(), verificacion.isConsultadaEnLinea());

        if (!verificacion.isValida()) {
            throw new ReferenciaInvalidaException(String.format("La referencia no es válida para %s: %s",
                    nombreServicio(elegido), verificacion.getMensajeRespuesta()), verificacion.getCodigoRespuesta());
        }
        ProductoCatalogoEntity mostrado = pago != null ? pago : elegido;
        return VerificacionReferenciaResponse.builder()
                .folioVerificacion(verificacion.getFolio())
                .consultadaEnLinea(verificacion.isConsultadaEnLinea())
                .saldo(verificacion.getSaldo())
                .mensaje(verificacion.getMensajeRespuesta())
                .idServicio(request.getIdServicio())
                .idProductoPago(verificacion.getIdProductoPago())
                .servicio(mostrado.getServicio())
                .producto(mostrado.getProducto())
                .logoUrl(enriquecedor.logoUrl(request.getIdServicio()))
                .referencia(referencia)
                .expiraEn(verificacion.getExpiraEn())
                .build();
    }

    private static ProductoCatalogoEntity primero(List<ProductoCatalogoEntity> productos, TipoOperacionEnum tipo) {
        return productos.stream()
                .filter(p -> TipoOperacionEnum.desde(p.getTipoFront()) == tipo)
                .min(Comparator.comparing(ProductoCatalogoEntity::getIdProducto))
                .orElse(null);
    }

    private static void validarFormato(String referencia, ProductoCatalogoEntity producto) {
        if (TIPO_REFERENCIA_CODIGO_BARRAS.equalsIgnoreCase(producto.getTipoReferencia()) && !referencia.chars().allMatch(Character::isDigit)) {
            throw new ReferenciaInvalidaException(String.format(
                    "%s se paga con el código de barras del recibo: capture solo los dígitos", nombreServicio(producto)), null);
        }
    }

    private static String nombreServicio(ProductoCatalogoEntity producto) {
        return producto.getServicio() != null ? producto.getServicio() : "el servicio " + producto.getIdServicio();
    }

    private void consultarGestoPago(VerificacionReferenciaEntity verificacion, ProductoCatalogoEntity consulta) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("idProducto", consulta.getIdProducto());
        payload.put("idServicio", consulta.getIdServicio());
        payload.put("referencia", verificacion.getReferencia());
        Map<String, String> formulario = Map.of(
                GestoPagoTransaccionClient.PARAM_RANDOM, String.valueOf(clock.millis()),
                GestoPagoTransaccionClient.PARAM_SIGNED, cifrador.cifrar(aJson(payload)));

        String xml = enviar(formulario, tokenHandler.tokenVigente());
        GestoPagoVerificacionResultado resultado = xmlParser.parsearVerificacion(xml);
        if (!resultado.esValida() && !resultado.esReferenciaInvalida()) {
            // Cualquier otro código (por ejemplo 05 "Origen Valido") es una falla del proveedor, no de la referencia: no se
            // le dice al cliente que su referencia es inválida. Renovar el token no corrige el 05 (comprobado en el sandbox).
            log.error("verifyReference respondió un código no esperado: {} ({})", resultado.codigo(), resultado.texto());
            throw new ExternalServiceException(String.format("El procesador de pagos no pudo verificar la referencia (código %s: %s); "
                    + "intente más tarde", resultado.codigo(), resultado.texto()), 502);
        }
        verificacion.setConsultadaEnLinea(true);
        verificacion.setValida(resultado.esValida());
        verificacion.setCodigoRespuesta(resultado.codigo());
        verificacion.setMensajeRespuesta(recortar(resultado.texto()));
        verificacion.setSaldo(resultado.saldo());
        verificacion.setRespuestaGestoPago(xml);
    }

    private String enviar(Map<String, String> formulario, String token) {
        try {
            try {
                return cliente.verifyReference("Bearer " + token, formulario);
            } catch (ExternalServiceAuthException expirado) {
                return cliente.verifyReference("Bearer " + tokenHandler.renovarToken(), formulario);
            }
        } catch (ExternalServiceAuthException rechazado) {
            throw new TokenGestoPagoException("El procesador de pagos rechazó el token de autorización; intente más tarde");
        } catch (ExternalServiceException e) {
            throw new ExternalServiceException("No fue posible verificar la referencia con el procesador de pagos (HTTP "
                    + e.getStatusCode() + ")", e, 502);
        } catch (FeignException e) {
            if (EnvioTransaccionHandler.esFalloDeHandshake(e)) {
                throw new CanalSeguroGestoPagoException("No fue posible establecer un canal seguro con el procesador de pagos", e);
            }
            throw new ExternalServiceTimeoutException("El procesador de pagos no respondió la verificación de la referencia; intente de nuevo", e);
        }
    }

    private String aJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new CifradoGestoPagoException("No fue posible preparar la consulta para el procesador de pagos", e);
        }
    }

    private static String recortar(String texto) {
        return texto == null || texto.length() <= 300 ? texto : texto.substring(0, 300);
    }
}
