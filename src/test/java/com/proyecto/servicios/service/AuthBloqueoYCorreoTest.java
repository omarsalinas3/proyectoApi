package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.model.cliente.request.LoginRequest;
import com.proyecto.servicios.model.cliente.response.LoginResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.security.JwtService;
import com.proyecto.servicios.service.Impl.AuthServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Inicio de sesión de una app bancaria: solo usuario y contraseña, bloqueo tras 5 contraseñas incorrectas y sin
 * token mientras el correo no se confirme con el código del registro.
 */
@DisplayName("Pruebas Unitarias - AuthServiceImpl: bloqueo y confirmación del correo")
class AuthBloqueoYCorreoTest {

    private final LoginRepository loginRepository = mock(LoginRepository.class);
    private final CryptoService crypto = mock(CryptoService.class);
    private final JwtService jwt = mock(JwtService.class);
    private final CodigoVerificacionService codigos = mock(CodigoVerificacionService.class);
    private final CodigoVerificacionServiceImplTest.RelojMovil reloj = new CodigoVerificacionServiceImplTest.RelojMovil();
    private final AuthServiceImpl servicio = new AuthServiceImpl(loginRepository, mock(UsuarioRepository.class), crypto, jwt,
            reloj, codigos);

    private final CodigoVerificacionService.Desafio desafio =
            new CodigoVerificacionService.Desafio("6f1c2d3e-4b5a-4c6d-8e7f-9a0b1c2d3e4f", "an***@gmail.com", 300, 60);

    private UsuarioEntity usuario;
    private LoginEntity login;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "exigirCorreoVerificado", true);
        ReflectionTestUtils.setField(servicio, "defaultTimeoutSeconds", 300);
        ReflectionTestUtils.setField(servicio, "ejecutivoUsuario", "ejecutivo");
        ReflectionTestUtils.setField(servicio, "ejecutivoPassword", "");
        usuario = UsuarioEntity.builder().id(5L).nombre("Ana").correo("ana@gmail.com").activo(true).correoVerificado(true).build();
        login = LoginEntity.builder().usuario(usuario).passwordHash("$2a$hash").datosBiometricosPrecision(new BigDecimal("7"))
                .build();
        when(crypto.hashBusqueda(anyString())).thenAnswer(i -> "h:" + i.getArgument(0));
        when(loginRepository.findByUsernameHash("h:ana")).thenReturn(Optional.of(login));
        when(crypto.verifyPassword("Correcta#1", "$2a$hash")).thenReturn(true);
        when(jwt.generarToken(any(), anyString())).thenReturn("jwt");
    }

    private LoginRequest con(String password) {
        return LoginRequest.builder().username("ana").password(password).build();
    }

    @Test
    @DisplayName("5 contraseñas incorrectas bloquean 15 minutos, incluso con la contraseña correcta; luego se libera")
    void bloqueo() {
        for (int i = 1; i <= 4; i++) {
            assertThrows(CredencialesInvalidasException.class, () -> servicio.login(con("Mala")));
            assertEquals(i, login.getIntentosFallidos());
        }
        assertThrows(CredencialesInvalidasException.class, () -> servicio.login(con("Mala")));
        assertNotNull(login.getBloqueadoHasta(), "al quinto intento se bloquea");

        CredencialesInvalidasException ex = assertThrows(CredencialesInvalidasException.class,
                () -> servicio.login(con("Correcta#1")));
        assertTrue(ex.getMessage().contains("15 minutos"), ex.getMessage());
        verify(crypto, times(5)).verifyPassword(anyString(), anyString());

        reloj.avanzar(Duration.ofMinutes(15).plusSeconds(1));
        LoginResponse sesion = servicio.login(con("Correcta#1"));
        assertEquals("jwt", sesion.getToken());
        assertEquals(0, login.getIntentosFallidos());
        assertNull(login.getBloqueadoHasta());
    }

    @Test
    @DisplayName("Bloqueo de un login sin cliente asociado: no falla al registrar el log")
    void bloqueoSinCliente() {
        login.setUsuario(null);
        login.setIntentosFallidos(4);
        assertThrows(CredencialesInvalidasException.class, () -> servicio.login(con("Mala")));
        assertNotNull(login.getBloqueadoHasta());
    }

    @Test
    @DisplayName("Un Face ID que no coincide también cuenta como intento fallido")
    void faceIdFallido() {
        login.setIntentosFallidos(null);
        assertThrows(CredencialesInvalidasException.class,
                () -> servicio.login(LoginRequest.builder().username("ana").bandera(2).faceIdBiometrico(1L).build()));
        assertEquals(1, login.getIntentosFallidos());
    }

    @Test
    @DisplayName("Contraseña correcta con el correo sin confirmar: no hay token, se envía el código")
    void correoSinConfirmar() {
        usuario.setCorreoVerificado(false);
        when(codigos.iniciarVerificacionCorreo(login, "ana")).thenReturn(desafio);

        LoginResponse respuesta = servicio.login(con("Correcta#1"));

        assertTrue(respuesta.getRequiereCodigo());
        assertNull(respuesta.getToken());
        assertEquals(desafio.id(), respuesta.getDesafioId());
        assertEquals("an***@gmail.com", respuesta.getDestinoCodigo());
        assertEquals(300L, respuesta.getCodigoExpiraEnSegundos());
        assertEquals(60L, respuesta.getReenvioDisponibleEnSegundos());
        verify(jwt, never()).generarToken(any(), anyString());

        ReflectionTestUtils.setField(servicio, "exigirCorreoVerificado", false);
        assertEquals("jwt", servicio.login(con("Correcta#1")).getToken(), "con la verificación desactivada entra directo");
    }

    @Test
    @DisplayName("Confirmar el correo inicia la sesión; un cliente dado de baja no entra")
    void verificarCorreo() {
        when(codigos.verificarCorreo(desafio.id(), "123456"))
                .thenReturn(new CodigoVerificacionService.Verificado(login, "ana"));

        LoginResponse sesion = servicio.verificarCorreo(desafio.id(), "123456");
        assertEquals("jwt", sesion.getToken());
        assertTrue(login.getSesionActiva());

        usuario.setActivo(false);
        assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(desafio.id(), "123456"));
    }

    @Test
    @DisplayName("Registro: envía el código de confirmación; reenvío; desactivado devuelve null")
    void registroYReenvio() {
        when(codigos.iniciarVerificacionCorreo(login, "ana")).thenReturn(desafio);
        when(codigos.reenviarVerificacionCorreo(desafio.id())).thenReturn(desafio);

        assertEquals(desafio.id(), servicio.iniciarVerificacionRegistro(" ana ").getDesafioId());
        assertTrue(servicio.reenviarCodigoCorreo(desafio.id()).getRequiereCodigo());
        assertThrows(CredencialesInvalidasException.class, () -> servicio.iniciarVerificacionRegistro("nadie"));

        ReflectionTestUtils.setField(servicio, "exigirCorreoVerificado", false);
        assertNull(servicio.iniciarVerificacionRegistro("ana"));
    }
}
