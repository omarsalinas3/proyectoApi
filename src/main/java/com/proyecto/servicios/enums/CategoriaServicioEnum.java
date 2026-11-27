package com.proyecto.servicios.enums;

import java.util.Arrays;

/**
 * Categorías de servicio de GestoPago ({@code idCatTipoServicio} del catálogo), según su documentación.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
public enum CategoriaServicioEnum {

    MOVISTAR(1, "Movistar"),
    TELCEL(2, "Telcel"),
    ATT(3, "AT&T"),
    UNEFON(4, "Unefon"),
    PAGO_DE_SERVICIOS(5, "Pago de servicios"),
    NEXTEL(6, "Nextel"),
    IMPUESTOS_GOBIERNO(7, "Pago de impuestos / Gobierno"),
    PRODUCTOS_FINANCIEROS(8, "Productos financieros"),
    PRODUCTOS_POR_CATALOGO(9, "Productos por catálogo"),
    SERVICIOS_DE_PREPAGO(10, "Servicios de prepago"),
    ENTRETENIMIENTO(11, "Entretenimiento"),
    VIRGIN(12, "Virgin"),
    OTRAS_RECARGAS(13, "Otras recargas"),
    SEGUROS(14, "Venta de seguros"),
    AGUA(15, "Pago de derechos de agua"),
    JUEGOS_Y_SORTEOS(16, "Juegos y sorteos"),
    AUTOPISTAS_Y_TRANSPORTES(18, "Autopistas y transportes"),
    OTROS(0, "Otros servicios");

    private final int id;
    private final String nombre;

    CategoriaServicioEnum(int id, String nombre) {
        this.id = id;
        this.nombre = nombre;
    }

    public String getNombre() {
        return nombre;
    }

    public static CategoriaServicioEnum desde(Integer idCatTipoServicio) {
        if (idCatTipoServicio == null) {
            return OTROS;
        }
        return Arrays.stream(values()).filter(c -> c.id == idCatTipoServicio).findFirst().orElse(OTROS);
    }
}
