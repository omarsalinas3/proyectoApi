package com.proyecto.servicios.enums;

import com.proyecto.servicios.exception.ValidacionNegocioException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Catálogos (enums) y su normalización")
class EnumsTest {

    @ParameterizedTest
    @CsvSource({"m,M", "Masculino,M", "HOMBRE,M", " h ,M", "F,F", "femenino,F", "Mujer,F", "otro,OTRO",
            "NO_BINARIO,OTRO", "nb,OTRO"})
    @DisplayName("Sexo: acepta abreviaturas y sinónimos")
    void sexoNormaliza(String entrada, String esperado) {
        assertEquals(esperado, SexoEnum.normalizar(entrada));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Sexo vacío toma M por defecto")
    void sexoPorDefecto(String entrada) {
        assertEquals("M", SexoEnum.normalizar(entrada));
    }

    @Test
    @DisplayName("Sexo fuera del catálogo se rechaza")
    void sexoInvalido() {
        ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class, () -> SexoEnum.normalizar("X"));
        assertTrue(ex.getMessage().contains("'X'"));
    }

    @ParameterizedTest
    @CsvSource({"soltera,SOLTERO", "SOLTERO,SOLTERO", "Casado,CASADO", "casada,CASADO", "Unión libre,UNION_LIBRE",
            "UNIONLIBRE,UNION_LIBRE", "concubinato,UNION_LIBRE", "divorciado,DIVORCIADO", "Divorciada,DIVORCIADO",
            "viudo,VIUDO", "VIUDA,VIUDO", "UNIÓN_LIBRE,UNION_LIBRE"})
    @DisplayName("Estado civil: acepta femenino, espacios y acentos")
    void estadoCivilNormaliza(String entrada, String esperado) {
        assertEquals(esperado, EstadoCivilEnum.normalizar(entrada));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    @DisplayName("Estado civil vacío toma SOLTERO por defecto")
    void estadoCivilPorDefecto(String entrada) {
        assertEquals("SOLTERO", EstadoCivilEnum.normalizar(entrada));
    }

    @Test
    @DisplayName("Estado civil fuera del catálogo se rechaza")
    void estadoCivilInvalido() {
        assertThrows(ValidacionNegocioException.class, () -> EstadoCivilEnum.normalizar("comprometido"));
    }

    @Test
    @DisplayName("Códigos de respuesta: éxito, error y búsqueda por número")
    void codigosDeRespuesta() {
        assertTrue(CodigoRespuestaEnum.EXITO.esExitoso());
        assertFalse(CodigoRespuestaEnum.EXITO.esError());
        assertFalse(CodigoRespuestaEnum.ERROR_INTERNO.esExitoso());
        assertTrue(CodigoRespuestaEnum.ERROR_INTERNO.esError());
        assertEquals(CodigoRespuestaEnum.ERROR_2FA_INVALIDO, CodigoRespuestaEnum.desdeCodigo(52));
        assertEquals(CodigoRespuestaEnum.ERROR_INTERNO, CodigoRespuestaEnum.desdeCodigo(12345));
    }

    @Test
    @DisplayName("Tipo de operación según tipoFront del catálogo")
    void tipoOperacion() {
        assertEquals(TipoOperacionEnum.NO_DISPONIBLE, TipoOperacionEnum.desde(null));
        assertEquals(TipoOperacionEnum.RECARGA, TipoOperacionEnum.desde(1));
        assertEquals(TipoOperacionEnum.PAGO_SERVICIO, TipoOperacionEnum.desde(2));
        assertEquals(TipoOperacionEnum.CONSULTA_REFERENCIA, TipoOperacionEnum.desde(4));
        assertEquals(TipoOperacionEnum.NO_DISPONIBLE, TipoOperacionEnum.desde(3));
    }
}
