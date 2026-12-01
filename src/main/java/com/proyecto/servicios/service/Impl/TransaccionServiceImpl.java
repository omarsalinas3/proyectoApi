package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.entity.transaccion.TransaccionEntity;
import com.proyecto.servicios.enums.CategoriaServicioEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.ProductoNoDisponibleException;
import com.proyecto.servicios.model.transaccion.response.CodigoPagoResponse;
import com.proyecto.servicios.service.CodigoVerificacionService;
import java.math.BigDecimal;
import com.proyecto.servicios.exception.TransaccionNoEncontradaException;
import com.proyecto.servicios.model.common.PaginaResponse;
import com.proyecto.servicios.model.transaccion.request.HistorialTransaccionesRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionHistorialResponse;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import com.proyecto.servicios.util.MensajeProveedor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.proyecto.servicios.handler.transaccion.ConfirmTxHandler;
import com.proyecto.servicios.handler.transaccion.SendTxHandler;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.TransaccionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Punto de entrada de negocio de las transacciones: delega cada operación en su handler.
 *
 * <p>No se marca como {@code @Transactional}: los handlers abren transacciones cortas propias para no mantener
 * bloqueada la cuenta mientras se espera la respuesta de GestoPago.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Service
@RequiredArgsConstructor
public class TransaccionServiceImpl implements TransaccionService {

    private final SendTxHandler sendTxHandler;
    private final ConfirmTxHandler confirmTxHandler;
    private final TransaccionRepository transaccionRepository;
    private final ProductoCatalogoRepository productoRepository;
    private final EnriquecedorCatalogo enriquecedor;
    private final CodigoVerificacionService codigoVerificacion;

    @Override
    public TransaccionResponse enviar(TransaccionRequest request, UsuarioAutenticado usuario) {
        return sendTxHandler.ejecutar(request, usuario);
    }

    @Override
    public TransaccionResponse confirmar(String upc, UsuarioAutenticado usuario) {
        return confirmTxHandler.ejecutar(upc, usuario);
    }

    @Override
    @Transactional(readOnly = true)
    public PaginaResponse<TransaccionHistorialResponse> historial(HistorialTransaccionesRequest request, UsuarioAutenticado usuario) {
        Long clienteId = clienteDe(usuario);
        Pageable pagina = PageRequest.of(request.getPagina() != null ? request.getPagina() : 0,
                request.getTamanio() != null ? request.getTamanio() : 10);
        Page<TransaccionEntity> transacciones = request.getEstatus() == null
                ? transaccionRepository.findByUsuarioIdOrderByFechaCreacionDesc(clienteId, pagina)
                : transaccionRepository.findByUsuarioIdAndEstatusOrderByFechaCreacionDesc(clienteId, request.getEstatus(), pagina);
        Map<Long, ProductoCatalogoEntity> productos = productoRepository
                .findAllById(transacciones.getContent().stream().map(TransaccionEntity::getIdProducto).distinct().toList())
                .stream().collect(Collectors.toMap(ProductoCatalogoEntity::getIdProducto, Function.identity()));
        return PaginaResponse.de(transacciones, tx -> resumen(tx, productos.get(tx.getIdProducto())));
    }

    @Override
    @Transactional(readOnly = true)
    public TransaccionHistorialResponse detalle(String upc, UsuarioAutenticado usuario) {
        Long clienteId = clienteDe(usuario);
        // Una operación de otro cliente responde igual que una inexistente, para no revelar que existe
        TransaccionEntity tx = transaccionRepository.findByUpc(upc)
                .filter(t -> clienteId.equals(t.getUsuario().getId()))
                .orElseThrow(() -> new TransaccionNoEncontradaException("No existe una transacción con el UPC " + upc));
        TransaccionHistorialResponse detalle = resumen(tx, productoRepository.findById(tx.getIdProducto()).orElse(null));
        detalle.setCodigoProveedor(tx.getCodigoRespuesta());
        detalle.setNumCuenta(tx.getCuenta().getNumeroCuenta());
        detalle.setComision(tx.getComision());
        detalle.setFechaActualizacion(tx.getFechaActualizacion());
        return detalle;
    }

    @Override
    public CodigoPagoResponse solicitarCodigo(Long idProducto, BigDecimal monto, UsuarioAutenticado usuario) {
        Long clienteId = pagadorDe(usuario);
        ProductoCatalogoEntity producto = productoRepository.findById(idProducto)
                .orElseThrow(() -> new ProductoNoDisponibleException(String.format(
                        "El producto %d no existe en el catálogo; consulte GET /api/v1/productos", idProducto)));
        return respuesta(codigoVerificacion.iniciarPago(clienteId, idProducto, monto, concepto(producto)));
    }

    @Override
    public CodigoPagoResponse reenviarCodigo(String desafioId, UsuarioAutenticado usuario) {
        return respuesta(codigoVerificacion.reenviarPago(pagadorDe(usuario), desafioId));
    }

    private static String concepto(ProductoCatalogoEntity producto) {
        String nombre = producto.getProducto() != null ? producto.getProducto() : "Producto " + producto.getIdProducto();
        return producto.getServicio() != null && !nombre.toLowerCase().contains(producto.getServicio().toLowerCase())
                ? producto.getServicio() + " - " + nombre
                : nombre;
    }

    private static CodigoPagoResponse respuesta(CodigoVerificacionService.Desafio desafio) {
        return CodigoPagoResponse.builder()
                .desafioId(desafio.id())
                .destino(desafio.destino())
                .expiraEnSegundos(desafio.expiraEnSegundos())
                .reenvioDisponibleEnSegundos(desafio.reenvioEnSegundos())
                .build();
    }

    private static Long pagadorDe(UsuarioAutenticado usuario) {
        if (usuario.esEjecutivo() || usuario.clienteId() == null) {
            throw new AccesoDenegadoException("Solo el cliente que paga puede pedir el código de autorización");
        }
        return usuario.clienteId();
    }

    private static Long clienteDe(UsuarioAutenticado usuario) {
        if (usuario.esEjecutivo() || usuario.clienteId() == null) {
            throw new AccesoDenegadoException("El historial de pagos es personal: solo lo consulta el cliente que pagó");
        }
        return usuario.clienteId();
    }

    private TransaccionHistorialResponse resumen(TransaccionEntity tx, ProductoCatalogoEntity producto) {
        boolean pagoDeServicio = tx.getReferencia() != null;
        return TransaccionHistorialResponse.builder()
                .upc(tx.getUpc())
                .fecha(tx.getFechaCreacion())
                .estatus(tx.getEstatus())
                .idServicio(tx.getIdServicio())
                .idProducto(tx.getIdProducto())
                .servicio(producto != null ? producto.getServicio() : null)
                .producto(producto != null ? producto.getProducto() : null)
                .categoria(producto != null ? CategoriaServicioEnum.desde(producto.getIdCatTipoServicio()).getNombre() : null)
                .logoUrl(enriquecedor.logoUrl(tx.getIdServicio()))
                .referencia(tx.getReferencia())
                .telefono(pagoDeServicio ? null : tx.getTelefono())
                .monto(tx.getMonto())
                .folio(tx.getNumAutorizacion())
                .idTransaccionProveedor(tx.getIdTxGestoPago())
                .mensajeProveedor(MensajeProveedor.limpiar(tx.getMensajeRespuesta()))
                .leyenda(producto != null && producto.getLegend() != null && !producto.getLegend().isBlank()
                        ? producto.getLegend().trim() : null)
                .build();
    }
}
