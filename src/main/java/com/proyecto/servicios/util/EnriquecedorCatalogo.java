package com.proyecto.servicios.util;

import com.proyecto.servicios.enums.CategoriaServicioEnum;
import com.proyecto.servicios.enums.TipoOperacionEnum;
import com.proyecto.servicios.model.producto.dto.ProductoItemDTO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Completa cada producto del catálogo con lo que necesitan las apps web y móvil: logotipo del proveedor, imagen de
 * ayuda para ubicar la referencia, nombre de la categoría, tipo de operación y si su referencia se puede verificar
 * en línea con GestoPago.
 *
 * <p>Las imágenes son las URL públicas que documenta GestoPago, calculadas con el {@code idServicio}; no se guardan
 * imágenes ni datos simulados. Un servicio admite verificación en línea cuando el catálogo incluye para el mismo
 * {@code idServicio} un producto de consulta ({@code tipoFront} 4).</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Component
public class EnriquecedorCatalogo {

    private final String urlImagenes;

    public EnriquecedorCatalogo(@Value("${gestopago.imagenes.url:https://gestopago.portalventas.net/sistema/images/gestopago}")
                                String urlImagenes) {
        this.urlImagenes = urlImagenes.endsWith("/") ? urlImagenes.substring(0, urlImagenes.length() - 1) : urlImagenes;
    }

    public String logoUrl(Integer idServicio) {
        return idServicio == null ? null : urlImagenes + "/servicios/" + idServicio + ".png";
    }

    public String imagenAyudaUrl(Integer idServicio) {
        return idServicio == null ? null : urlImagenes + "/referencias/" + idServicio + ".jpg";
    }

    /**
     * Agrega los datos de presentación a cada producto (modifica la lista recibida y la devuelve).
     */
    public List<ProductoItemDTO> enriquecer(List<ProductoItemDTO> productos) {
        if (productos == null || productos.isEmpty()) {
            return productos;
        }
        Map<Integer, Long> consultaPorServicio = productos.stream()
                .filter(p -> p.getIdServicio() != null && p.getIdProducto() != null)
                .filter(p -> TipoOperacionEnum.desde(p.getTipoFront()) == TipoOperacionEnum.CONSULTA_REFERENCIA)
                .collect(Collectors.toMap(ProductoItemDTO::getIdServicio, ProductoItemDTO::getIdProducto, Math::min));

        for (ProductoItemDTO p : productos) {
            TipoOperacionEnum tipo = TipoOperacionEnum.desde(p.getTipoFront());
            p.setTipoOperacion(tipo.name());
            p.setCategoria(CategoriaServicioEnum.desde(p.getIdCatTipoServicio()).getNombre());
            p.setLogoUrl(logoUrl(p.getIdServicio()));
            boolean conReferencia = tipo == TipoOperacionEnum.PAGO_SERVICIO || tipo == TipoOperacionEnum.CONSULTA_REFERENCIA;
            p.setImagenAyudaUrl(conReferencia ? imagenAyudaUrl(p.getIdServicio()) : null);
            Long idConsulta = conReferencia ? consultaPorServicio.get(p.getIdServicio()) : null;
            p.setVerificacionEnLinea(conReferencia ? idConsulta != null : null);
            p.setIdProductoVerificacion(idConsulta);
        }
        return productos;
    }
}
