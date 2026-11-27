package com.proyecto.servicios.service;

import com.proyecto.servicios.client.GestoPagoAuthClient;
import com.proyecto.servicios.entity.gestopago.GestoPagoToken;
import com.proyecto.servicios.mapper.GestoPagoTokenMapper;
import com.proyecto.servicios.model.gestopago.GestoPagoAuthResponse;
import com.proyecto.servicios.repositorys.gestopago.GestoPagoTokenRepository;
import com.proyecto.servicios.service.Impl.GestoPagoTokenServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * GestoPago solo permite pedir un token al día: estas pruebas fijan cuándo se pide (no hay token, venció, está
 * inactivo o vacío) y cuándo no (sigue vigente), y que un fallo del proveedor nunca tumba la aplicación.
 */
@DisplayName("Pruebas Unitarias - GestoPagoTokenServiceImpl")
class GestoPagoTokenServiceImplTest {

    private static final int DISTRIBUIDOR = 1316;
    private static final String DISPOSITIVO = "GPS1316TEST";

    private final GestoPagoAuthClient authClient = mock(GestoPagoAuthClient.class);
    private final GestoPagoTokenRepository repositorio = mock(GestoPagoTokenRepository.class);
    private final GestoPagoTokenMapper mapper = Mappers.getMapper(GestoPagoTokenMapper.class);
    private final GestoPagoTokenServiceImpl servicio = new GestoPagoTokenServiceImpl(authClient, repositorio, mapper);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "idDistribuidor", DISTRIBUIDOR);
        ReflectionTestUtils.setField(servicio, "codigoDispositivo", DISPOSITIVO);
        ReflectionTestUtils.setField(servicio, "password", "clave-sandbox");
        ReflectionTestUtils.setField(servicio, "vigenciaHoras", 23L);
    }

    private static GestoPagoAuthResponse respuesta(String token) {
        GestoPagoAuthResponse r = new GestoPagoAuthResponse();
        r.setToken(token);
        r.setTokenType("Bearer");
        r.setExpiresIn(86_400L);
        r.setStatus(200);
        return r;
    }

    private static GestoPagoToken token(String valor, Boolean activo, LocalDateTime actualizado, LocalDateTime creado) {
        GestoPagoToken t = new GestoPagoToken();
        t.setIdDistribuidor(DISTRIBUIDOR);
        t.setCodigoDispositivo(DISPOSITIVO);
        t.setToken(valor);
        t.setActivo(activo);
        t.setFechaActualizacion(actualizado);
        t.setFechaCreacion(creado);
        return t;
    }

    private void tokenGuardado(GestoPagoToken t) {
        when(repositorio.findByIdDistribuidorAndCodigoDispositivo(DISTRIBUIDOR, DISPOSITIVO)).thenReturn(Optional.ofNullable(t));
    }

    @Test
    @DisplayName("Sin token guardado: autentica y crea el registro activo del distribuidor y dispositivo")
    void renovarCreaRegistro() {
        tokenGuardado(null);
        when(authClient.authenticate(DISTRIBUIDOR, DISPOSITIVO, "clave-sandbox")).thenReturn(respuesta("tok-1"));

        servicio.renovarToken();

        ArgumentCaptor<GestoPagoToken> guardado = ArgumentCaptor.forClass(GestoPagoToken.class);
        verify(repositorio).save(guardado.capture());
        assertEquals("tok-1", guardado.getValue().getToken());
        assertEquals(DISTRIBUIDOR, guardado.getValue().getIdDistribuidor());
        assertEquals(DISPOSITIVO, guardado.getValue().getCodigoDispositivo());
        assertTrue(guardado.getValue().getActivo());
        assertEquals(86_400L, guardado.getValue().getExpiresIn());
    }

    @Test
    @DisplayName("Con token guardado: actualiza el mismo registro en lugar de crear otro")
    void renovarActualizaRegistro() {
        GestoPagoToken existente = token("viejo", true, LocalDateTime.now().minusDays(2), null);
        tokenGuardado(existente);
        when(authClient.authenticate(any(), any(), any())).thenReturn(respuesta("tok-2"));

        servicio.renovarToken();

        verify(repositorio).save(existente);
        assertEquals("tok-2", existente.getToken());
    }

    @Test
    @DisplayName("Respuesta nula o sin token: no guarda nada")
    void respuestaSinToken() {
        when(authClient.authenticate(any(), any(), any())).thenReturn(null, respuesta(null));

        servicio.renovarToken();
        servicio.renovarToken();

        verify(repositorio, never()).save(any());
    }

    @Test
    @DisplayName("Un error del proveedor se registra sin propagarse (la app sigue atendiendo)")
    void errorDelProveedor() {
        when(authClient.authenticate(any(), any(), any()))
                .thenThrow(new IllegalStateException("401 executing POST https://gp/getToken.do?password=secreto"));

        assertDoesNotThrow(servicio::renovarToken);
        verify(repositorio, never()).save(any());
    }

    @Test
    @DisplayName("Revisión periódica: con el token vigente NO se pide otro a GestoPago")
    void verificarVigenteNoRenueva() {
        tokenGuardado(token("tok", true, LocalDateTime.now().minusHours(1), null));

        servicio.verificarVigenciaToken();

        verifyNoInteractions(authClient);
    }

    @Test
    @DisplayName("Revisión periódica: sin token, vencido, inactivo, vacío o sin fechas → se renueva")
    void verificarRenuevaCuandoNoEsVigente() {
        when(authClient.authenticate(any(), any(), any())).thenReturn(respuesta("nuevo"));
        LocalDateTime hace1h = LocalDateTime.now().minusHours(1);
        GestoPagoToken[] casos = {
                null,
                token("tok", true, LocalDateTime.now().minusHours(24), null),
                token("tok", false, hace1h, null),
                token(null, true, hace1h, null),
                token("  ", true, hace1h, null),
                token("tok", true, null, null),
        };
        for (GestoPagoToken caso : casos) {
            tokenGuardado(caso);
            servicio.verificarVigenciaToken();
        }

        verify(authClient, times(casos.length)).authenticate(DISTRIBUIDOR, DISPOSITIVO, "clave-sandbox");
    }

    @Test
    @DisplayName("Sin fecha de actualización se toma la de creación para calcular la vigencia")
    void vigenciaPorFechaDeCreacion() {
        tokenGuardado(token("tok", true, null, LocalDateTime.now().minusHours(2)));

        servicio.verificarVigenciaToken();

        verifyNoInteractions(authClient);
    }

    @Test
    @DisplayName("obtenerTokenActivo: vigente se devuelve tal cual; vencido se renueva y se relee de la BD")
    void obtenerTokenActivo() {
        GestoPagoToken vigente = token("tok", true, LocalDateTime.now(), null);
        tokenGuardado(vigente);
        assertSame(vigente, servicio.obtenerTokenActivo(DISTRIBUIDOR, DISPOSITIVO).orElseThrow());
        verifyNoInteractions(authClient);

        GestoPagoToken vencido = token("viejo", true, LocalDateTime.now().minusDays(1), null);
        GestoPagoToken renovado = token("nuevo", true, LocalDateTime.now(), null);
        when(repositorio.findByIdDistribuidorAndCodigoDispositivo(DISTRIBUIDOR, DISPOSITIVO))
                .thenReturn(Optional.of(vencido)).thenReturn(Optional.of(vencido)).thenReturn(Optional.of(renovado));
        when(authClient.authenticate(any(), any(), any())).thenReturn(respuesta("nuevo"));

        assertEquals("nuevo", servicio.obtenerTokenActivo(DISTRIBUIDOR, DISPOSITIVO).orElseThrow().getToken());
        verify(authClient, times(1)).authenticate(any(), any(), any());
    }
}
