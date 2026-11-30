package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.exception.SesionExpiradaException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.cliente.request.LoginRequest;
import com.proyecto.servicios.model.cliente.response.LoginResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.security.JwtService;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.Impl.AuthServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Casos de {@link AuthServiceImpl} no cubiertos por {@link AuthServiceImplTest}: validaciones de entrada, Face ID,
 * migración de hash, login por correo/CURP, sesión por token (cliente y ejecutivo) y expiración por inactividad,
 * con un reloj fijo para que los segundos de inactividad sean exactos.
 */
@DisplayName("Pruebas Unitarias - AuthServiceImpl (casos adicionales)")
class AuthServiceImplCasosTest {

    private static final Instant AHORA = Instant.parse("2026-11-26T18:00:00Z");
    private static final OffsetDateTime AHORA_ODT = OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC);

    private final LoginRepository loginRepository = mock(LoginRepository.class);
    private final UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
    private final CryptoService cryptoService = mock(CryptoService.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final AuthServiceImpl servicio = new AuthServiceImpl(loginRepository, usuarioRepository, cryptoService,
            jwtService, Clock.fixed(AHORA, ZoneOffset.UTC), mock(com.proyecto.servicios.service.CodigoVerificacionService.class));

    private UsuarioEntity usuario;
    private LoginEntity login;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "defaultTimeoutSeconds", 300);
        ReflectionTestUtils.setField(servicio, "ejecutivoUsuario", "ejecutivo");
        ReflectionTestUtils.setField(servicio, "ejecutivoPassword", "Clave#Ejecutivo1");
        usuario = UsuarioEntity.builder().id(5L).nombre("Ana").activo(true).build();
        login = new LoginEntity();
        login.setUsuario(usuario);
        login.setPasswordHash("$2a$hash");
        login.setSesionActiva(true);
        login.setTiempoInactividadSegundos(120);
        login.setUltimaActividad(AHORA_ODT.minusSeconds(30));
        usuario.setLogin(login);
        when(cryptoService.hashBusqueda(anyString())).thenAnswer(i -> "h:" + i.getArgument(0));
        when(loginRepository.findByUsernameHash("h:ana")).thenReturn(Optional.of(login));
        when(jwtService.generarToken(any(), anyString())).thenReturn("jwt");
        when(jwtService.getExpiracionSegundos()).thenReturn(1800L);
    }

    private static LoginRequest peticion(Integer bandera, String usuario, String clave, Long faceId) {
        return LoginRequest.builder().bandera(bandera).username(usuario).password(clave).faceIdBiometrico(faceId).build();
    }

    @Nested
    @DisplayName("Validaciones de la petición de login")
    class Validaciones {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        @DisplayName("Sin nombre de usuario se rechaza antes de consultar la BD")
        void sinUsuario(String username) {
            LoginRequest request = peticion(1, username, "x", null);
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(request));
            verifyNoInteractions(loginRepository);
        }

        @Test
        @DisplayName("Petición nula se rechaza")
        void peticionNula() {
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(null));
        }

        @Test
        @DisplayName("Bandera distinta de 1 o 2 se rechaza indicando las opciones válidas")
        void banderaNoSoportada() {
            LoginRequest request = peticion(3, "ana", "x", null);
            ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class, () -> servicio.login(request));
            assertTrue(ex.getMessage().contains("1 = Contraseña"), ex.getMessage());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = " ")
        @DisplayName("Bandera 1 sin contraseña se rechaza")
        void sinContrasena(String clave) {
            LoginRequest request = peticion(1, "ana", clave, null);
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(request));
        }
    }

    @Nested
    @DisplayName("Login de cliente")
    class LoginCliente {

        @Test
        @DisplayName("Sin bandera se usa contraseña; un hash heredado se migra a BCrypt; sin timeout propio usa el de la app")
        void banderaPorDefectoYMigracionDeHash() {
            login.setTiempoInactividadSegundos(null);
            when(cryptoService.verifyPassword("Clave1!", "$2a$hash")).thenReturn(true);
            when(cryptoService.requiereMigracionHash("$2a$hash")).thenReturn(true);
            when(cryptoService.hashPassword("Clave1!")).thenReturn("$2a$nuevo");

            LoginResponse r = servicio.login(peticion(null, "  ana ", "Clave1!", null));

            assertEquals("$2a$nuevo", login.getPasswordHash());
            assertEquals(300, r.getTiempoInactividadSegundos());
            assertEquals(LocalDate.of(2026, 11, 26), r.getUltimaActividad());
            assertEquals(AHORA_ODT, login.getUltimaActividad());
            assertTrue(login.getSesionActiva());
            assertEquals("jwt", r.getToken());
            assertEquals(1800L, r.getExpiraEnSegundos());
        }

        @Test
        @DisplayName("Sin timeout configurado en la app se usan 300 segundos")
        void timeoutPorDefectoSinConfiguracion() {
            ReflectionTestUtils.setField(servicio, "defaultTimeoutSeconds", null);
            login.setTiempoInactividadSegundos(null);
            when(cryptoService.verifyPassword(any(), any())).thenReturn(true);

            assertEquals(300, servicio.login(peticion(1, "ana", "Clave1!", null)).getTiempoInactividadSegundos());
        }

        @Test
        @DisplayName("Se puede iniciar sesión con el correo (en minúsculas) o con la CURP (en mayúsculas)")
        void loginPorCorreoYCurp() {
            when(cryptoService.verifyPassword(any(), any())).thenReturn(true);
            when(usuarioRepository.findByCorreo("ana@correo.mx")).thenReturn(Optional.of(usuario));
            when(usuarioRepository.findByCorreo("heca800101mdfrrn09")).thenReturn(Optional.empty());
            when(usuarioRepository.findByCurp("HECA800101MDFRRN09")).thenReturn(Optional.of(usuario));

            assertEquals(5L, servicio.login(peticion(1, "Ana@Correo.MX", "Clave1!", null)).getUsuarioId());
            assertEquals(5L, servicio.login(peticion(1, "heca800101mdfrrn09", "Clave1!", null)).getUsuarioId());
        }

        @Test
        @DisplayName("Un login sin cliente asociado emite el token sin id de cliente")
        void loginSinUsuarioAsociado() {
            login.setUsuario(null);
            when(cryptoService.verifyPassword(any(), any())).thenReturn(true);

            LoginResponse r = servicio.login(peticion(1, "ana", "Clave1!", null));

            assertNull(r.getUsuarioId());
            verify(jwtService).generarToken(eq(new UsuarioAutenticado(null, "ana", RolEnum.CLIENTE)), anyString());
        }

        @Test
        @DisplayName("Face ID (bandera 2): coincide con la precisión registrada → token; no coincide → credenciales inválidas")
        void faceId() {
            login.setDatosBiometricosPrecision(new BigDecimal("987654"));

            assertEquals("jwt", servicio.login(peticion(2, "ana", null, 987654L)).getToken());

            LoginRequest distinto = peticion(2, "ana", null, 111L);
            assertThrows(CredencialesInvalidasException.class, () -> servicio.login(distinto));
        }

        @Test
        @DisplayName("Face ID sin el dato biométrico en la petición se rechaza")
        void faceIdSinDato() {
            LoginRequest request = peticion(2, "ana", null, null);
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(request));
        }
    }

    @Nested
    @DisplayName("Login del ejecutivo")
    class LoginEjecutivo {

        @Test
        @DisplayName("El ejecutivo solo entra con contraseña (bandera 1) y la contraseña es obligatoria")
        void restricciones() {
            LoginRequest conFaceId = peticion(2, "ejecutivo", null, 1L);
            LoginRequest sinClave = peticion(1, "ejecutivo", " ", null);
            LoginRequest claveNula = peticion(1, "ejecutivo", null, null);
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(conFaceId));
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(sinClave));
            assertThrows(ValidacionNegocioException.class, () -> servicio.login(claveNula));
        }

        @Test
        @DisplayName("Sin contraseña de ejecutivo configurada, 'ejecutivo' se trata como un cliente más")
        void sinClaveConfigurada() {
            ReflectionTestUtils.setField(servicio, "ejecutivoPassword", "");
            when(loginRepository.findByUsernameHash("h:ejecutivo")).thenReturn(Optional.empty());
            when(usuarioRepository.findByCorreo("ejecutivo")).thenReturn(Optional.empty());
            when(usuarioRepository.findByCurp("EJECUTIVO")).thenReturn(Optional.empty());

            LoginRequest request = peticion(1, "ejecutivo", "Clave#Ejecutivo1", null);
            assertThrows(CredencialesInvalidasException.class, () -> servicio.login(request));
            verify(jwtService, never()).generarToken(any(), anyString());
        }

        @Test
        @DisplayName("Sin usuario de ejecutivo configurado tampoco hay login de ejecutivo")
        void sinUsuarioConfigurado() {
            ReflectionTestUtils.setField(servicio, "ejecutivoUsuario", null);
            when(cryptoService.verifyPassword(any(), any())).thenReturn(true);

            assertEquals("CLIENTE", servicio.login(peticion(1, "ana", "Clave1!", null)).getRol());
        }

        @Test
        @DisplayName("Estado y logout del ejecutivo no tocan la BD")
        void estadoYLogout() {
            UsuarioAutenticado ejecutivo = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);

            LoginResponse estado = servicio.verificarEstadoSesion(ejecutivo, null);
            LoginResponse salida = servicio.logout(ejecutivo);

            assertTrue(estado.getSesionActiva());
            assertEquals("EJECUTIVO", estado.getRol());
            assertFalse(salida.getSesionActiva());
            verifyNoInteractions(loginRepository);
        }
    }

    @Nested
    @DisplayName("Sesión del cliente autenticado por token")
    class SesionPorToken {

        private final UsuarioAutenticado ana = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);

        @Test
        @DisplayName("Estado de sesión: usa el timeout del cliente si no se envía uno y calcula los segundos restantes")
        void estado() {
            when(loginRepository.findByUsuarioId(5L)).thenReturn(Optional.of(login));

            LoginResponse r = servicio.verificarEstadoSesion(ana, 0);

            assertEquals(120, r.getTiempoInactividadSegundos());
            assertEquals(90L, r.getSegundosRestantesInactividad());
            assertEquals(5L, r.getUsuarioId());
            assertEquals(AHORA_ODT, login.getUltimaActividad());
        }

        @Test
        @DisplayName("Estado de sesión cerrada → SesionExpiradaException; cliente sin login → credenciales inválidas")
        void estadoInvalido() {
            login.setSesionActiva(false);
            when(loginRepository.findByUsuarioId(5L)).thenReturn(Optional.of(login));
            when(loginRepository.findByUsuarioId(6L)).thenReturn(Optional.empty());
            UsuarioAutenticado otro = new UsuarioAutenticado(6L, "otro", RolEnum.CLIENTE);

            assertThrows(SesionExpiradaException.class, () -> servicio.verificarEstadoSesion(ana, null));
            assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarEstadoSesion(otro, null));
            assertThrows(CredencialesInvalidasException.class, () -> servicio.logout(otro));
        }

        @Test
        @DisplayName("Sin última actividad se mide desde la creación; sin ninguna fecha la inactividad es 0")
        void inactividadSinUltimaActividad() {
            when(loginRepository.findByUsuarioId(5L)).thenReturn(Optional.of(login));
            login.setUltimaActividad(null);
            login.setFechaCreacion(AHORA_ODT.minusSeconds(100));
            assertEquals(20L, servicio.verificarEstadoSesion(ana, null).getSegundosRestantesInactividad());

            login.setUltimaActividad(null);
            login.setFechaCreacion(null);
            assertEquals(120L, servicio.verificarEstadoSesion(ana, null).getSegundosRestantesInactividad());
        }

        @Test
        @DisplayName("Logout por token cierra la sesión y conserva la fecha de última actividad")
        void logout() {
            when(loginRepository.findByUsuarioId(5L)).thenReturn(Optional.of(login));

            LoginResponse r = servicio.logout(ana);

            assertFalse(login.getSesionActiva());
            assertEquals(0L, r.getSegundosRestantesInactividad());
            assertEquals(LocalDate.of(2026, 11, 26), r.getUltimaActividad());
            verify(loginRepository).save(login);
        }

        @Test
        @DisplayName("Logout de un login sin cliente ni actividad registrada")
        void logoutSinDatos() {
            login.setUsuario(null);
            login.setUltimaActividad(null);

            LoginResponse r = servicio.logout("ana");

            assertNull(r.getUsuarioId());
            assertNull(r.getUltimaActividad());
        }

        @Test
        @DisplayName("Validar token: cliente dado de baja, usuario inexistente y expiración por inactividad")
        void validarSesionToken() {
            when(loginRepository.findConUsuarioByUsuarioId(5L)).thenReturn(Optional.of(login));
            when(loginRepository.findConUsuarioByUsuarioId(9L)).thenReturn(Optional.empty());

            assertThrows(CredencialesInvalidasException.class, () -> servicio.validarSesionToken(9L, null));

            usuario.setActivo(false);
            SesionExpiradaException baja = assertThrows(SesionExpiradaException.class, () -> servicio.validarSesionToken(5L, null));
            assertTrue(baja.getMessage().contains("dado de baja"), baja.getMessage());

            usuario.setActivo(true);
            login.setUltimaActividad(AHORA_ODT.minusSeconds(121));
            SesionExpiradaException inactiva = assertThrows(SesionExpiradaException.class, () -> servicio.validarSesionToken(5L, null));
            assertTrue(inactiva.getMessage().contains("121 segundos"), inactiva.getMessage());
            assertFalse(login.getSesionActiva());
            verify(loginRepository).save(login);
        }
    }
}
