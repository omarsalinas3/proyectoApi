package com.proyecto.servicios.repositorys.cliente;

import com.proyecto.servicios.entity.cliente.CuentaEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.model.cliente.request.ClienteBusquedaRequest;
import com.proyecto.servicios.model.cliente.request.CuentaBusquedaRequest;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Las Specifications arman la consulta con el Criteria API: aquí se comprueba con dobles de Root/CriteriaBuilder qué
 * condición agrega cada filtro, con qué valor normalizado (mayúsculas, minúsculas, recorte) y que los filtros vacíos
 * no agregan nada. Los valores siempre viajan como parámetros: nunca se concatena SQL.
 */
@DisplayName("Pruebas Unitarias - Specifications de clientes y cuentas")
@SuppressWarnings("unchecked")
class SpecificationsTest {

    private static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");

    private Root<UsuarioEntity> raizUsuario;
    private Root<CuentaEntity> raizCuenta;
    private final CriteriaQuery<?> consulta = mock(CriteriaQuery.class);
    private final CriteriaBuilder cb = mock(CriteriaBuilder.class, RETURNS_DEEP_STUBS);
    private final Predicate resultado = mock(Predicate.class);
    private Predicate[] condiciones;

    @BeforeEach
    void setUp() {
        raizUsuario = mock(Root.class, RETURNS_DEEP_STUBS);
        raizCuenta = mock(Root.class, RETURNS_DEEP_STUBS);
        when(cb.and(any(Predicate[].class))).thenAnswer(i -> {
            condiciones = (Predicate[]) i.getRawArguments()[0];
            return resultado;
        });
    }

    @Test
    @DisplayName("Clientes: cada filtro informado agrega su condición con el valor normalizado")
    void clientesTodosLosFiltros() {
        ClienteBusquedaRequest filtros = ClienteBusquedaRequest.builder()
                .id(7L).curp(" heca800101mdfrrn09 ").rfc("heca800101ab1").correo(" Ana@Correo.MX ")
                .numeroCuenta(" 1234567890123456 ").nombre(" ANA ").activo(true)
                .fechaRegistroDesde(LocalDate.of(2026, 11, 1)).fechaRegistroHasta(LocalDate.of(2026, 11, 26)).build();

        Predicate p = UsuarioSpecifications.conFiltros(filtros, MEXICO).toPredicate(raizUsuario, consulta, cb);

        assertSame(resultado, p);
        assertEquals(9, condiciones.length);
        verify(cb).equal(raizUsuario.get("id"), 7L);
        verify(cb).equal(raizUsuario.get("curp"), "HECA800101MDFRRN09");
        verify(cb).equal(raizUsuario.get("rfc"), "HECA800101AB1");
        verify(cb).equal(raizUsuario.get("correo"), "ana@correo.mx");
        verify(raizUsuario).join("cuenta", JoinType.INNER);
        verify(cb).equal(raizUsuario.join("cuenta", JoinType.INNER).get("numeroCuenta"), "1234567890123456");
        verify(cb, times(4)).like(any(), eq("%ana%"));
        verify(cb).equal(raizUsuario.get("activo"), true);
        // Días calendario en hora de México (UTC-6): desde el 1 a las 00:00 y hasta antes del 27 a las 00:00
        verify(cb).greaterThanOrEqualTo(ArgumentMatchers.<Expression<OffsetDateTime>>any(),
                eq(OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.ofHours(-6))));
        verify(cb).lessThan(ArgumentMatchers.<Expression<OffsetDateTime>>any(),
                eq(OffsetDateTime.of(2026, 11, 27, 0, 0, 0, 0, ZoneOffset.ofHours(-6))));
    }

    @Test
    @DisplayName("Clientes: sin filtros (o con textos en blanco) no se agrega ninguna condición ni el join de cuenta")
    void clientesSinFiltros() {
        ClienteBusquedaRequest filtros = ClienteBusquedaRequest.builder()
                .curp(" ").rfc("").correo("  ").numeroCuenta("").nombre(" ").build();

        UsuarioSpecifications.conFiltros(filtros, MEXICO).toPredicate(raizUsuario, consulta, cb);

        assertEquals(0, condiciones.length);
        verify(raizUsuario, never()).join(anyString(), any(JoinType.class));
        verify(cb, never()).like(any(), anyString());
    }

    @Test
    @DisplayName("Cuentas: número (recortado), cliente y estatus")
    void cuentasTodosLosFiltros() {
        CuentaBusquedaRequest filtros = CuentaBusquedaRequest.builder()
                .numeroCuenta(" 1234 ").clienteId(5L).estatus("ACTIVA").build();

        CuentaSpecifications.conFiltros(filtros).toPredicate(raizCuenta, consulta, cb);

        assertEquals(3, condiciones.length);
        verify(cb).equal(raizCuenta.get("numeroCuenta"), "1234");
        verify(cb).equal(raizCuenta.get("usuario").get("id"), 5L);
        verify(cb).equal(raizCuenta.get("estatus"), "ACTIVA");
    }

    @Test
    @DisplayName("Cuentas: filtros vacíos o en blanco no agregan condiciones")
    void cuentasSinFiltros() {
        CuentaSpecifications.conFiltros(CuentaBusquedaRequest.builder().numeroCuenta(" ").estatus("").build())
                .toPredicate(raizCuenta, consulta, cb);

        assertEquals(0, condiciones.length);
    }
}
