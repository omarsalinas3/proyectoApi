package com.proyecto.servicios.mapper;

import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Métodos {@code default} escritos a mano en {@link ClienteMapper} (el resto lo genera MapStruct).
 */
@DisplayName("Pruebas Unitarias - ClienteMapper (métodos propios)")
class ClienteMapperTest {

    private final ClienteMapper mapper = Mappers.getMapper(ClienteMapper.class);

    @Test
    @DisplayName("Nombre completo: une nombre, segundo nombre y apellidos recortando espacios")
    void nombreCompleto() {
        UsuarioEntity u = UsuarioEntity.builder().nombre(" Ana ").segundoNombre(" Lucía ")
                .apellidoPaterno(" Pérez ").apellidoMaterno(" Gómez ").build();

        assertEquals("Ana Lucía Pérez Gómez", mapper.construirNombreCompleto(u));
    }

    @Test
    @DisplayName("Nombre completo: omite las partes nulas o en blanco")
    void nombreCompletoParcial() {
        assertEquals("Ana Pérez", mapper.construirNombreCompleto(UsuarioEntity.builder()
                .nombre("Ana").segundoNombre(" ").apellidoPaterno("Pérez").apellidoMaterno("").build()));
        assertEquals(" Pérez", mapper.construirNombreCompleto(UsuarioEntity.builder().apellidoPaterno("Pérez").build()));
        assertEquals("", mapper.construirNombreCompleto(UsuarioEntity.builder().apellidoPaterno(" ").build()));
        assertNull(mapper.construirNombreCompleto(null));
    }

    @Test
    @DisplayName("Fecha con zona → solo la fecha; nulo → nulo")
    void soloFecha() {
        assertEquals(LocalDate.of(2026, 11, 26),
                mapper.map(OffsetDateTime.of(2026, 11, 26, 23, 59, 0, 0, ZoneOffset.ofHours(-6))));
        assertNull(mapper.map(null));
    }
}
