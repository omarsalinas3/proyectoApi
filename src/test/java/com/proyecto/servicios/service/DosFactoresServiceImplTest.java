package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.exception.DosFactoresInvalidoException;
import com.proyecto.servicios.exception.DosFactoresNoConfiguradoException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.model.cliente.response.DosFactoresResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.security.TotpGenerador;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.Impl.DosFactoresServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Segundo factor (TOTP) con el generador real y un reloj fijo: el código que calcularía la app de autenticación del
 * cliente en ese instante se acepta una sola vez, y el secreto se guarda cifrado.
 */
@DisplayName("Pruebas Unitarias - DosFactoresServiceImpl")
class DosFactoresServiceImplTest {

    private static final Instant AHORA = Instant.parse("2026-11-26T18:00:15Z");

    private final LoginRepository loginRepository = mock(LoginRepository.class);
    private final CryptoService cryptoService = mock(CryptoService.class);
    private final TotpGenerador totp = new TotpGenerador();
    private final DosFactoresServiceImpl servicio = new DosFactoresServiceImpl(loginRepository, cryptoService, totp,
            Clock.fixed(AHORA, ZoneOffset.UTC));

    private final UsuarioAutenticado ana = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);
    private LoginEntity login;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "emisor", "ProyectoApi");
        login = new LoginEntity();
        login.setUsuario(UsuarioEntity.builder().id(5L).build());
        login.setTotpActivo(false);
        when(loginRepository.findByUsuarioId(5L)).thenReturn(Optional.of(login));
        // Cifrado reversible de prueba: basta para comprobar que se guarda cifrado y se descifra al verificar
        when(cryptoService.encrypt(anyString())).thenAnswer(i -> "cifrado:" + i.getArgument(0));
        when(cryptoService.decrypt(anyString())).thenAnswer(i -> i.<String>getArgument(0).substring("cifrado:".length()));
    }

    @Test
    @DisplayName("Activación completa: iniciar guarda el secreto cifrado y confirmar con el código vigente lo activa")
    void activacionCompleta() {
        DosFactoresResponse inicio = servicio.iniciarActivacion(ana);

        assertFalse(inicio.getActivo());
        assertEquals("cifrado:" + inicio.getSecreto(), login.getTotpSecretoCifrado());
        assertTrue(inicio.getUriProvisionamiento().startsWith("otpauth://totp/"), inicio.getUriProvisionamiento());
        assertTrue(inicio.getUriProvisionamiento().contains("ProyectoApi"));
        assertNull(login.getTotpUltimoPaso());

        DosFactoresResponse confirmado = servicio.confirmarActivacion(ana, totp.codigoEn(inicio.getSecreto(), AHORA));

        assertTrue(confirmado.getActivo());
        assertTrue(login.getTotpActivo());
        assertEquals(AHORA.getEpochSecond() / 30, login.getTotpUltimoPaso());
        verify(loginRepository, times(2)).save(login);
    }

    @Test
    @DisplayName("No se puede iniciar ni confirmar si el 2FA ya está activo")
    void yaActivo() {
        login.setTotpActivo(true);

        assertThrows(ValidacionNegocioException.class, () -> servicio.iniciarActivacion(ana));
        assertThrows(ValidacionNegocioException.class, () -> servicio.confirmarActivacion(ana, "123456"));
        verify(loginRepository, never()).save(any(LoginEntity.class));
    }

    @Test
    @DisplayName("Confirmar sin haber iniciado la activación indica el endpoint para iniciarla")
    void confirmarSinIniciar() {
        DosFactoresNoConfiguradoException ex = assertThrows(DosFactoresNoConfiguradoException.class,
                () -> servicio.confirmarActivacion(ana, "123456"));
        assertTrue(ex.getMessage().contains("/api/v1/auth/2fa/activar"), ex.getMessage());
    }

    @Test
    @DisplayName("Un código incorrecto no activa el 2FA")
    void codigoIncorrecto() {
        servicio.iniciarActivacion(ana);

        assertThrows(DosFactoresInvalidoException.class, () -> servicio.confirmarActivacion(ana, "000000x"));
        assertFalse(login.getTotpActivo());
    }

    @Test
    @DisplayName("validarCodigo: el código vigente se acepta una vez; reutilizarlo se rechaza")
    void validarCodigoUnaSolaVez() {
        String secreto = totp.generarSecreto();
        login.setTotpActivo(true);
        login.setTotpSecretoCifrado("cifrado:" + secreto);
        String codigo = totp.codigoEn(secreto, AHORA);

        assertDoesNotThrow(() -> servicio.validarCodigo(5L, codigo));
        assertThrows(DosFactoresInvalidoException.class, () -> servicio.validarCodigo(5L, codigo));
        verify(loginRepository, times(1)).save(login);
    }

    @Test
    @DisplayName("Pago sin código de correo y sin app autenticadora (o sin secreto): se pide el código del correo")
    void validarSinConfigurar() {
        DosFactoresNoConfiguradoException ex = assertThrows(DosFactoresNoConfiguradoException.class,
                () -> servicio.validarCodigo(5L, "123456"));
        assertTrue(ex.getMessage().contains("correo"), ex.getMessage());

        login.setTotpActivo(true);
        assertThrows(DosFactoresNoConfiguradoException.class, () -> servicio.validarCodigo(5L, "123456"));
        verify(loginRepository, never()).save(any(LoginEntity.class));
    }

    @Test
    @DisplayName("Pago con app autenticadora activa y sin código: código inválido")
    void pagoSinCodigoConTotpActivo() {
        login.setTotpActivo(true);
        login.setTotpSecretoCifrado("cifrado:" + totp.generarSecreto());

        assertThrows(DosFactoresInvalidoException.class, () -> servicio.validarCodigo(5L, " "));
        assertThrows(DosFactoresInvalidoException.class, () -> servicio.validarCodigo(5L, null));
    }

    @Test
    @DisplayName("verificarCodigoTotp: válido una vez; inválido, reutilizado o sin TOTP devuelve false sin excepción")
    void verificarCodigoTotp() {
        String secreto = totp.generarSecreto();
        String codigo = totp.codigoEn(secreto, AHORA);
        assertFalse(servicio.verificarCodigoTotp(5L, codigo), "sin TOTP activo");
        assertFalse(servicio.estaActivo(5L));

        login.setTotpActivo(true);
        login.setTotpSecretoCifrado("cifrado:" + secreto);
        assertTrue(servicio.estaActivo(5L));
        assertFalse(servicio.verificarCodigoTotp(5L, "000000x"));
        assertTrue(servicio.verificarCodigoTotp(5L, codigo));
        assertFalse(servicio.verificarCodigoTotp(5L, codigo), "un código no se acepta dos veces");
        when(loginRepository.findByUsuarioId(9L)).thenReturn(Optional.empty());
        assertFalse(servicio.verificarCodigoTotp(9L, codigo));
        assertFalse(servicio.estaActivo(9L));
        assertFalse(servicio.estaActivo(null));
    }

    @Test
    @DisplayName("Cliente sin credenciales registradas → credenciales inválidas")
    void clienteSinLogin() {
        when(loginRepository.findByUsuarioId(9L)).thenReturn(Optional.empty());
        UsuarioAutenticado otro = new UsuarioAutenticado(9L, "otro", RolEnum.CLIENTE);

        assertThrows(CredencialesInvalidasException.class, () -> servicio.validarCodigo(9L, "123456"));
        assertThrows(CredencialesInvalidasException.class, () -> servicio.iniciarActivacion(otro));
    }

    @Test
    @DisplayName("El código rechazado de un login sin cliente asociado también se informa como inválido")
    void codigoRechazadoSinUsuario() {
        login.setUsuario(null);
        login.setTotpActivo(true);
        login.setTotpSecretoCifrado("cifrado:" + totp.generarSecreto());

        assertThrows(DosFactoresInvalidoException.class, () -> servicio.validarCodigo(5L, "abcdef"));
    }

    @Test
    @DisplayName("El ejecutivo no usa el segundo factor de transacciones")
    void ejecutivo() {
        UsuarioAutenticado ejecutivo = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);

        assertThrows(AccesoDenegadoException.class, () -> servicio.iniciarActivacion(ejecutivo));
        verifyNoInteractions(loginRepository);
    }
}
