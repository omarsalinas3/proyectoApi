package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.SesionExpiradaException;
import com.proyecto.servicios.model.cliente.request.LoginRequest;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.security.JwtService;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.Impl.AuthServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Sesión única: iniciar sesión en otro dispositivo (web o app) invalida el token anterior.
 */
@DisplayName("Pruebas Unitarias - Sesión única por usuario")
class SesionUnicaTest {

    private final LoginRepository loginRepository = mock(LoginRepository.class);
    private final CryptoService crypto = mock(CryptoService.class);
    private final AuthServiceImpl servicio = new AuthServiceImpl(loginRepository, mock(UsuarioRepository.class), crypto,
            new JwtService("clave-de-pruebas-de-al-menos-32-bytes-para-hmac", 30),
            new CodigoVerificacionServiceImplTest.RelojMovil(), mock(CodigoVerificacionService.class));

    private LoginEntity login;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "exigirCorreoVerificado", true);
        ReflectionTestUtils.setField(servicio, "defaultTimeoutSeconds", 300);
        ReflectionTestUtils.setField(servicio, "ejecutivoUsuario", "ejecutivo");
        ReflectionTestUtils.setField(servicio, "ejecutivoPassword", "Clave#Ejecutivo1");
        UsuarioEntity usuario = UsuarioEntity.builder().id(5L).nombre("Ana").activo(true).correoVerificado(true).build();
        login = LoginEntity.builder().usuario(usuario).passwordHash("$2a$hash").build();
        when(crypto.hashBusqueda(anyString())).thenAnswer(i -> "h:" + i.getArgument(0));
        when(loginRepository.findByUsernameHash("h:ana")).thenReturn(Optional.of(login));
        when(loginRepository.findConUsuarioByUsuarioId(5L)).thenReturn(Optional.of(login));
        when(loginRepository.findByUsuarioId(5L)).thenReturn(Optional.of(login));
        when(crypto.verifyPassword("Correcta#1", "$2a$hash")).thenReturn(true);
    }

    private String entrar() {
        return servicio.login(LoginRequest.builder().username("ana").password("Correcta#1").build()).getToken();
    }

    @Test
    @DisplayName("Entrar en otro dispositivo cierra la sesión del primero; la nueva sigue funcionando")
    void otroDispositivoCierraLaSesionAnterior() {
        JwtService jwt = (JwtService) ReflectionTestUtils.getField(servicio, "jwtService");
        String web = entrar();
        String sesionWeb = jwt.sesionDe(web);
        assertEquals(sesionWeb, login.getSesionId());
        assertDoesNotThrow(() -> servicio.validarSesionToken(5L, sesionWeb));

        String app = entrar();
        String sesionApp = jwt.sesionDe(app);
        assertNotEquals(sesionWeb, sesionApp);

        SesionExpiradaException ex = assertThrows(SesionExpiradaException.class, () -> servicio.validarSesionToken(5L, sesionWeb));
        assertTrue(ex.getMessage().contains("otro dispositivo"), ex.getMessage());
        assertDoesNotThrow(() -> servicio.validarSesionToken(5L, sesionApp));
    }

    @Test
    @DisplayName("Cerrar sesión borra la sesión vigente")
    void logoutBorraLaSesion() {
        entrar();
        servicio.logout(new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE));
        assertNull(login.getSesionId());
        assertFalse(login.getSesionActiva());
    }

    @Test
    @DisplayName("Ejecutivo: solo vale el token de su último inicio de sesión; tras cerrar sesión se libera")
    void ejecutivo() {
        JwtService jwt = (JwtService) ReflectionTestUtils.getField(servicio, "jwtService");
        assertDoesNotThrow(() -> servicio.validarSesionEjecutivo("cualquiera"), "sin sesión registrada (reinicio) se acepta");
        LoginRequest req = LoginRequest.builder().username("ejecutivo").password("Clave#Ejecutivo1").build();
        String primero = jwt.sesionDe(servicio.login(req).getToken());
        String segundo = jwt.sesionDe(servicio.login(req).getToken());

        assertThrows(SesionExpiradaException.class, () -> servicio.validarSesionEjecutivo(primero));
        assertDoesNotThrow(() -> servicio.validarSesionEjecutivo(segundo));

        servicio.logout(new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO));
        assertDoesNotThrow(() -> servicio.validarSesionEjecutivo(primero));
    }

    @Test
    @DisplayName("El token lleva la sesión como identificador (jti)")
    void tokenConSesion() {
        JwtService jwt = new JwtService("clave-de-pruebas-de-al-menos-32-bytes-para-hmac", 30);
        String token = jwt.generarToken(new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE), "sesion-123");
        assertEquals("sesion-123", jwt.sesionDe(token));
        assertEquals(5L, jwt.validarToken(token).clienteId());
        assertNotNull(jwt.sesionDe(jwt.generarToken(new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE))));
        verify(loginRepository, never()).save(any());
    }
}
