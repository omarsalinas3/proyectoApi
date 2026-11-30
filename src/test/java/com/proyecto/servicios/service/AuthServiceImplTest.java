package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.exception.SesionExpiradaException;
import com.proyecto.servicios.model.cliente.request.LoginRequest;
import com.proyecto.servicios.model.cliente.response.LoginResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.service.Impl.AuthServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Pruebas Unitarias - AuthServiceImpl")
class AuthServiceImplTest {

    @Mock
    private LoginRepository loginRepository;

    @Mock
    private CryptoService cryptoService;

    @Mock
    private com.proyecto.servicios.security.JwtService jwtService;

    @Mock
    private BiometricService biometricService;

    @Spy
    private Clock clock = Clock.systemDefaultZone();

    @InjectMocks
    private AuthServiceImpl authService;

    private LoginEntity loginEntity;
    private UsuarioEntity usuarioEntity;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(authService, "defaultTimeoutSeconds", 300);

        usuarioEntity = UsuarioEntity.builder()
                .id(1L)
                .nombre("Carlos")
                .apellidoPaterno("Hernandez")
                .build();

        loginEntity = LoginEntity.builder()
                .id(1L)
                .usuario(usuarioEntity)
                .usernameCifrado("enc_carlos.h95")
                .passwordHash("hashed_password_123")
                .datosBiometricosCifrados("enc_biometrics_123")
                .datosBiometricosPrecision(new BigDecimal("0.987654"))
                .sesionActiva(false)
                .tiempoInactividadSegundos(300)
                .ultimaActividad(OffsetDateTime.now())
                .fechaCreacion(OffsetDateTime.now())
                .build();
    }

    @Test
    @DisplayName("Debe iniciar sesión exitosamente cuando las credenciales son válidas")
    void testLoginExitoso() {
        LoginRequest request = LoginRequest.builder()
                .bandera(1)
                .username("carlos.h95")
                .password("Password123!")
                .build();

        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(cryptoService.verifyPassword("Password123!", "hashed_password_123")).thenReturn(true);
        when(loginRepository.save(any(LoginEntity.class))).thenReturn(loginEntity);

        LoginResponse response = authService.login(request);

        assertNotNull(response);
        assertEquals(1L, response.getUsuarioId());
        assertTrue(response.getSesionActiva());
        assertEquals("carlos.h95", response.getUsername());
        assertEquals(300, response.getTiempoInactividadSegundos());
        verify(loginRepository).save(any(LoginEntity.class));
    }

    @Test
    @DisplayName("Debe lanzar CredencialesInvalidasException cuando la contraseña no coincide")
    void testLoginContrasenaInvalida() {
        LoginRequest request = LoginRequest.builder()
                .username("carlos.h95")
                .password("PasswordInvalido")
                .build();

        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(cryptoService.verifyPassword("PasswordInvalido", "hashed_password_123")).thenReturn(false);

        assertThrows(CredencialesInvalidasException.class, () -> authService.login(request));
        // El intento fallido se guarda para bloquear el acceso tras 5 contraseñas incorrectas
        assertEquals(1, loginEntity.getIntentosFallidos());
        verify(loginRepository).save(loginEntity);
    }

    @Test
    @DisplayName("Debe validar vigencia de sesión activa correctamente dentro del tiempo límite")
    void testVerificarEstadoSesionValida() {
        loginEntity.setSesionActiva(true);
        loginEntity.setUltimaActividad(OffsetDateTime.now().minusSeconds(10));

        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(loginRepository.save(any(LoginEntity.class))).thenReturn(loginEntity);

        LoginResponse response = authService.verificarEstadoSesion("carlos.h95", 300);

        assertNotNull(response);
        assertTrue(response.getSesionActiva());
        assertEquals("carlos.h95", response.getUsername());
        verify(loginRepository).save(any(LoginEntity.class));
    }

    @Test
    @DisplayName("Debe desactivar sesión (sesionActiva = false) y lanzar SesionExpiradaException cuando supera el timeout dinámico")
    void testVerificarEstadoSesionExpirada() {
        loginEntity.setSesionActiva(true);
        loginEntity.setUltimaActividad(OffsetDateTime.now().minusSeconds(350)); // 350 segundos de inactividad

        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));

        assertThrows(SesionExpiradaException.class, () -> authService.verificarEstadoSesion("carlos.h95", 300));
        assertFalse(loginEntity.getSesionActiva());
        verify(loginRepository).save(loginEntity);
    }

    @Test
    @DisplayName("Debe cerrar sesión correctamente (logout)")
    void testLogoutExitoso() {
        loginEntity.setSesionActiva(true);

        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(loginRepository.save(any(LoginEntity.class))).thenReturn(loginEntity);

        LoginResponse response = authService.logout("carlos.h95");

        assertNotNull(response);
        assertFalse(response.getSesionActiva());
        assertEquals(1L, response.getUsuarioId());
        verify(loginRepository).save(loginEntity);
    }

    @Test
    @DisplayName("Usuario inexistente y contraseña incorrecta devuelven el mismo mensaje (sin enumeración de usuarios)")
    void testMensajeGenericoCredenciales() {
        com.proyecto.servicios.repositorys.cliente.UsuarioRepository usuarioRepository =
                mock(com.proyecto.servicios.repositorys.cliente.UsuarioRepository.class);
        ReflectionTestUtils.setField(authService, "usuarioRepository", usuarioRepository);
        when(cryptoService.hashBusqueda(anyString())).thenAnswer(i -> "enc_" + i.getArgument(0));
        when(loginRepository.findByUsernameHash("enc_nadie")).thenReturn(Optional.empty());
        when(usuarioRepository.findByCorreo("nadie")).thenReturn(Optional.empty());
        when(usuarioRepository.findByCurp("NADIE")).thenReturn(Optional.empty());
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(cryptoService.verifyPassword("Mala123!", "hashed_password_123")).thenReturn(false);

        LoginRequest usuarioInexistente = LoginRequest.builder().bandera(1).username("nadie").password("Mala123!").build();
        LoginRequest claveIncorrecta = LoginRequest.builder().bandera(1).username("carlos.h95").password("Mala123!").build();
        CredencialesInvalidasException noExiste = assertThrows(CredencialesInvalidasException.class,
                () -> authService.login(usuarioInexistente));
        CredencialesInvalidasException malaClave = assertThrows(CredencialesInvalidasException.class,
                () -> authService.login(claveIncorrecta));
        assertEquals(noExiste.getMessage(), malaClave.getMessage());
    }

    @Test
    @DisplayName("Face ID debe rechazarse si el cliente no tiene biometría registrada")
    void testFaceIdSinBiometriaRegistrada() {
        loginEntity.setDatosBiometricosPrecision(null);
        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));

        LoginRequest request = LoginRequest.builder().bandera(2).username("carlos.h95").faceIdBiometrico(123L).build();

        assertThrows(CredencialesInvalidasException.class, () -> authService.login(request));
        verify(loginRepository, never()).save(any(LoginEntity.class));
    }

    @Test
    @DisplayName("Un cliente dado de baja no puede iniciar sesión")
    void testClienteInactivoNoInicia() {
        usuarioEntity.setActivo(false);
        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(cryptoService.verifyPassword("Password123!", "hashed_password_123")).thenReturn(true);

        LoginRequest request = LoginRequest.builder().bandera(1).username("carlos.h95").password("Password123!").build();

        assertThrows(CredencialesInvalidasException.class, () -> authService.login(request));
        verify(loginRepository, never()).save(any(LoginEntity.class));
    }

    @Test
    @DisplayName("El login exitoso devuelve un token Bearer con rol CLIENTE")
    void testLoginDevuelveToken() {
        when(cryptoService.hashBusqueda("carlos.h95")).thenReturn("enc_carlos.h95");
        when(loginRepository.findByUsernameHash("enc_carlos.h95")).thenReturn(Optional.of(loginEntity));
        when(cryptoService.verifyPassword("Password123!", "hashed_password_123")).thenReturn(true);
        when(jwtService.generarToken(any(), anyString())).thenReturn("token.jwt.firmado");
        when(jwtService.getExpiracionSegundos()).thenReturn(1800L);

        LoginResponse response = authService.login(
                LoginRequest.builder().bandera(1).username("carlos.h95").password("Password123!").build());

        assertEquals("token.jwt.firmado", response.getToken());
        assertEquals("Bearer", response.getTipoToken());
        assertEquals("CLIENTE", response.getRol());
        assertEquals(1L, response.getUsuarioId());
        verify(jwtService).generarToken(eq(new com.proyecto.servicios.security.UsuarioAutenticado(
                1L, "carlos.h95", com.proyecto.servicios.enums.RolEnum.CLIENTE)), anyString());
    }

    @Test
    @DisplayName("El ejecutivo configurado obtiene un token con rol EJECUTIVO")
    void testLoginEjecutivo() {
        ReflectionTestUtils.setField(authService, "ejecutivoUsuario", "ejecutivo");
        ReflectionTestUtils.setField(authService, "ejecutivoPassword", "ClaveEjecutivo#2026");
        when(jwtService.generarToken(any(), anyString())).thenReturn("token.ejecutivo");

        LoginResponse response = authService.login(
                LoginRequest.builder().bandera(1).username("Ejecutivo").password("ClaveEjecutivo#2026").build());

        assertEquals("EJECUTIVO", response.getRol());
        assertEquals("token.ejecutivo", response.getToken());
        LoginRequest claveEquivocada = LoginRequest.builder().bandera(1).username("ejecutivo").password("otra").build();
        assertThrows(CredencialesInvalidasException.class, () -> authService.login(claveEquivocada));
        verifyNoInteractions(loginRepository);
    }

    @Test
    @DisplayName("Un token de una sesión cerrada (logout) deja de ser aceptado")
    void testValidarSesionTokenCerrada() {
        loginEntity.setSesionActiva(false);
        when(loginRepository.findConUsuarioByUsuarioId(1L)).thenReturn(Optional.of(loginEntity));

        assertThrows(SesionExpiradaException.class, () -> authService.validarSesionToken(1L, null));
    }

    @Test
    @DisplayName("Un token de una sesión activa renueva la última actividad")
    void testValidarSesionTokenActiva() {
        loginEntity.setSesionActiva(true);
        when(loginRepository.findConUsuarioByUsuarioId(1L)).thenReturn(Optional.of(loginEntity));

        assertDoesNotThrow(() -> authService.validarSesionToken(1L, null));
        verify(loginRepository).save(loginEntity);
    }
}
