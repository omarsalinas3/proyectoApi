package com.proyecto.servicios.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * Códigos postales de México (estado, municipio, ciudad y colonias) para autocompletar el domicilio del registro.
 *
 * <p>Datos de <a href="https://www.geonames.org">GeoNames</a> (licencia CC BY 4.0), convertidos al recurso
 * {@code catalogos/codigos-postales-mx.tsv.gz}: una línea por código postal con
 * {@code cp, estado, municipio, ciudad, colonias separadas por |}. Se carga en memoria la primera vez que se usa.</p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Component
public class CatalogoCodigosPostales {

    static final String RECURSO = "catalogos/codigos-postales-mx.tsv.gz";

    /** Datos de un código postal. */
    public record CodigoPostal(String codigoPostal, String estado, String municipio, String ciudad, List<String> colonias) {
    }

    private final Resource recurso;
    private volatile Map<String, CodigoPostal> codigos;

    @Autowired
    public CatalogoCodigosPostales() {
        this(new ClassPathResource(RECURSO));
    }

    public CatalogoCodigosPostales(Resource recurso) {
        this.recurso = recurso;
    }

    /** Busca un código postal de 5 dígitos. */
    public Optional<CodigoPostal> buscar(String codigoPostal) {
        if (codigoPostal == null || !codigoPostal.matches("\\d{5}")) {
            return Optional.empty();
        }
        return Optional.ofNullable(codigos().get(codigoPostal));
    }

    private Map<String, CodigoPostal> codigos() {
        Map<String, CodigoPostal> cargados = codigos;
        if (cargados == null) {
            synchronized (this) {
                cargados = codigos;
                if (cargados == null) {
                    cargados = cargar();
                    codigos = cargados;
                }
            }
        }
        return cargados;
    }

    private Map<String, CodigoPostal> cargar() {
        Map<String, CodigoPostal> mapa = new HashMap<>(40_000);
        try (InputStream entrada = new GZIPInputStream(recurso.getInputStream());
             BufferedReader lector = new BufferedReader(new InputStreamReader(entrada, StandardCharsets.UTF_8))) {
            String linea;
            while ((linea = lector.readLine()) != null) {
                if (linea.isBlank() || linea.startsWith("#")) {
                    continue;
                }
                String[] campos = linea.split("\t", -1);
                if (campos.length < 5) {
                    continue;
                }
                List<String> colonias = campos[4].isBlank() ? List.of() : Arrays.asList(campos[4].split("\\|"));
                mapa.put(campos[0], new CodigoPostal(campos[0], campos[1], campos[2], campos[3], List.copyOf(colonias)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el catálogo de códigos postales", e);
        }
        log.info("Catálogo de códigos postales cargado: {} códigos", mapa.size());
        return Map.copyOf(mapa);
    }
}
