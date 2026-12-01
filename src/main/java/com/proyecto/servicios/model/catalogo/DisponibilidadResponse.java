package com.proyecto.servicios.model.catalogo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Disponibilidad de cada dato consultado; un campo no consultado no se incluye en la respuesta.
 *
 * @param correoDisponible   false si el correo ya pertenece a otro cliente
 * @param usernameDisponible false si el nombre de usuario ya está en uso
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Disponibilidad del correo y/o usuario")
public record DisponibilidadResponse(
        @Schema(description = "false si el correo ya está registrado", example = "true") Boolean correoDisponible,
        @Schema(description = "false si el usuario ya está en uso", example = "true") Boolean usernameDisponible) {
}
