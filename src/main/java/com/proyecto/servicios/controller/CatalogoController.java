package com.proyecto.servicios.controller;

import com.proyecto.servicios.enums.RangoIngresoEnum;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.catalogo.CatalogoRegistroResponse;
import com.proyecto.servicios.model.catalogo.CodigoPostalRequest;
import com.proyecto.servicios.model.catalogo.DisponibilidadRequest;
import com.proyecto.servicios.model.catalogo.DisponibilidadResponse;
import com.proyecto.servicios.model.common.RespuestaApi;
import com.proyecto.servicios.service.DisponibilidadRegistroService;
import com.proyecto.servicios.util.CatalogoCodigosPostales;
import com.proyecto.servicios.util.CatalogoOcupaciones;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Arrays;

/**
 * Catálogos públicos del formulario de registro: ocupaciones, tabulador de ingresos y códigos postales.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@RestController
@RequestMapping("/api/v1/catalogos")
@RequiredArgsConstructor
@Tag(name = "Catálogos", description = "Ocupaciones, rangos de ingreso y códigos postales para el registro")
public class CatalogoController {

    private static final CacheControl UN_DIA = CacheControl.maxAge(Duration.ofDays(1)).cachePublic();

    private final CatalogoCodigosPostales codigosPostales;
    private final DisponibilidadRegistroService disponibilidad;

    @Operation(summary = "Catálogos del formulario de registro",
            description = "Ocupaciones (la opción «Otra» permite escribirla) y el tabulador de ingreso mensual. Al "
                    + "registrarse se envía la clave del rango en rangoIngreso y el ingreso debe caer dentro de él.")
    @ApiResponse(responseCode = "200", description = "Catálogos")
    @GetMapping(value = "/registro", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<CatalogoRegistroResponse>> registro() {
        CatalogoRegistroResponse catalogos = new CatalogoRegistroResponse(CatalogoOcupaciones.OCUPACIONES,
                Arrays.stream(RangoIngresoEnum.values())
                        .map(r -> new CatalogoRegistroResponse.RangoIngreso(r.name(), r.getEtiqueta(), r.getMinimo(), r.getMaximo()))
                        .toList());
        return ResponseEntity.ok().cacheControl(UN_DIA).body(RespuestaApi.exito("Catálogos del registro", catalogos));
    }

    @Operation(summary = "Consultar un código postal",
            description = "Devuelve el estado, municipio, ciudad y colonias de un código postal de México (datos de "
                    + "GeoNames, CC BY 4.0) para autocompletar el domicilio.")
    @ApiResponse(responseCode = "200", description = "Código postal encontrado")
    @ApiResponse(responseCode = "400", description = "El código postal no tiene 5 dígitos",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
    @ApiResponse(responseCode = "422", description = "El código postal no existe",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
    @PostMapping(value = "/codigos-postales", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<CatalogoCodigosPostales.CodigoPostal>> codigoPostal(
            @Valid @RequestBody CodigoPostalRequest request) {
        String codigoPostal = request.getCodigoPostal();
        CatalogoCodigosPostales.CodigoPostal datos = codigosPostales.buscar(codigoPostal)
                .orElseThrow(() -> new ValidacionNegocioException("No encontramos el código postal " + codigoPostal
                        + "; revisa que esté bien escrito o captura tu municipio y colonia a mano"));
        return ResponseEntity.ok(RespuestaApi.exito("Código postal encontrado", datos));
    }

    @Operation(summary = "Revisar si el correo o el usuario ya están registrados",
            description = "Lo usa el formulario de registro para avisar en el momento que el correo o el usuario ya "
                    + "están en uso, sin esperar a enviar el registro. Solo responde disponible o no disponible.")
    @ApiResponse(responseCode = "200", description = "Disponibilidad de cada dato consultado")
    @ApiResponse(responseCode = "400", description = "Formato inválido o sin datos que revisar",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RespuestaApi.class)))
    @PostMapping(value = "/disponibilidad", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RespuestaApi<DisponibilidadResponse>> disponibilidad(@Valid @RequestBody DisponibilidadRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(RespuestaApi.exito("Disponibilidad consultada", disponibilidad.consultar(request)));
    }
}
