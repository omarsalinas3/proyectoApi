package com.proyecto.servicios.security;

import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.exception.SesionExpiradaException;
import com.proyecto.servicios.service.AuthService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * El filtro autentica con el encabezado Bearer y, para clientes, exige que la sesión siga viva en la BD. Ante cualquier
 * rechazo deja el contexto vacío y el motivo en la petición para que el 401 lo explique; la cadena siempre continúa.
 */
@DisplayName("Pruebas Unitarias - JwtAuthenticationFilter")
class JwtAuthenticationFilterTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final AuthService authService = mock(AuthService.class);
    private final JwtAuthenticationFilter filtro = new JwtAuthenticationFilter(jwtService, authService);

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest peticion(String autorizacion) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/transacciones");
        if (autorizacion != null) {
            request.addHeader("Authorization", autorizacion);
        }
        return request;
    }

    private MockFilterChain filtrar(MockHttpServletRequest request) throws Exception {
        MockFilterChain cadena = new MockFilterChain();
        filtro.doFilter(request, new MockHttpServletResponse(), cadena);
        assertSame(request, cadena.getRequest(), "la cadena de filtros debe continuar siempre");
        return cadena;
    }

    private static Object motivo(MockHttpServletRequest request) {
        return request.getAttribute(JwtAuthenticationFilter.ATRIBUTO_ERROR_TOKEN);
    }

    @Test
    @DisplayName("Sin encabezado o con otro esquema (Basic) no se intenta autenticar")
    void sinBearer() throws Exception {
        filtrar(peticion(null));
        filtrar(peticion("Basic dXN1YXJpbzpjbGF2ZQ=="));

        verifyNoInteractions(jwtService, authService);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("Cliente con token válido (prefijo sin distinguir mayúsculas): valida la sesión y queda autenticado")
    void clienteValido() throws Exception {
        UsuarioAutenticado ana = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);
        when(jwtService.validarToken("tok.jwt")).thenReturn(ana);

        filtrar(peticion("bearer   tok.jwt "));

        verify(authService).validarSesionToken(5L, null);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertSame(ana, auth.getPrincipal());
        assertEquals("ROLE_CLIENTE", auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).findFirst().orElseThrow());
    }

    @Test
    @DisplayName("Ejecutivo: no tiene sesión en BD, así que no se consulta")
    void ejecutivo() throws Exception {
        when(jwtService.validarToken("tok")).thenReturn(new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO));

        filtrar(peticion("Bearer tok"));

        verify(authService, never()).validarSesionToken(anyLong(), any());
        verify(authService).validarSesionEjecutivo(null);
        assertEquals("ROLE_EJECUTIVO", SecurityContextHolder.getContext().getAuthentication()
                .getAuthorities().iterator().next().getAuthority());
    }

    @Test
    @DisplayName("Token expirado: motivo con la instrucción de volver a iniciar sesión")
    void tokenExpirado() throws Exception {
        when(jwtService.validarToken("tok")).thenThrow(new TokenExpiredException("expiró", Instant.now()));
        MockHttpServletRequest request = peticion("Bearer tok");

        filtrar(request);

        assertTrue(motivo(request).toString().contains("ha expirado"), motivo(request).toString());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("Token alterado o con firma inválida: motivo genérico sin detalles de la verificación")
    void tokenInvalido() throws Exception {
        when(jwtService.validarToken("tok")).thenThrow(new JWTVerificationException("The Token's Signature resulted invalid"));
        MockHttpServletRequest request = peticion("Bearer tok");

        filtrar(request);

        assertEquals("El token de acceso es inválido o fue alterado", motivo(request));
    }

    @Test
    @DisplayName("Sesión cerrada o cliente inexistente: el motivo es el mensaje del servicio y no queda autenticado")
    void sesionInvalida() throws Exception {
        when(jwtService.validarToken("a")).thenReturn(new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE));
        when(jwtService.validarToken("b")).thenReturn(new UsuarioAutenticado(6L, "beto", RolEnum.CLIENTE));
        doThrow(new SesionExpiradaException("La sesión fue cerrada")).when(authService).validarSesionToken(5L, null);
        doThrow(new CredencialesInvalidasException("El usuario del token ya no existe")).when(authService).validarSesionToken(6L, null);
        MockHttpServletRequest cerrada = peticion("Bearer a");
        MockHttpServletRequest inexistente = peticion("Bearer b");

        filtrar(cerrada);
        filtrar(inexistente);

        assertEquals("La sesión fue cerrada", motivo(cerrada));
        assertEquals("El usuario del token ya no existe", motivo(inexistente));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
