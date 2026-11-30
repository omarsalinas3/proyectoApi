package com.proyecto.servicios.service.Impl;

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
import com.proyecto.servicios.service.AuthService;
import com.proyecto.servicios.service.CodigoVerificacionService;
import com.proyecto.servicios.util.CryptoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementación del servicio de autenticación y gestión de sesiones dinámicas.
 *
 * <p>El login emite un token JWT. Los mensajes de error de credenciales son genéricos para no revelar
 * si un usuario existe (enumeración de usuarios).</p>
 *
 * @author Equipo de Desarrollo
 * @version 2.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final String MENSAJE_CREDENCIALES_INVALIDAS = "Usuario o credenciales incorrectas";
    private static final String TIPO_TOKEN = "Bearer";
    static final String MENSAJE_OTRO_DISPOSITIVO =
            "Tu sesión se abrió en otro dispositivo. Si no fuiste tú, cambia tu contraseña e inicia sesión de nuevo";

    private final LoginRepository loginRepository;
    private final UsuarioRepository usuarioRepository;
    private final CryptoService cryptoService;
    private final JwtService jwtService;
    private final Clock clock;
    private final CodigoVerificacionService codigoVerificacion;

    /** Sin correo confirmado (código del registro) no se entrega token. */
    @Value("${seguridad.registro.verificar-correo:true}")
    private boolean exigirCorreoVerificado;

    /** Contraseñas incorrectas seguidas antes de bloquear el acceso. */
    @Value("${seguridad.login.intentos-maximos:5}")
    private int intentosMaximos = 5;

    @Value("${seguridad.login.bloqueo-minutos:15}")
    private long minutosBloqueo = 15;

    @Value("${seguridad.sesion.default-timeout-seconds:300}")
    private Integer defaultTimeoutSeconds;

    /**
     * Sesión vigente del ejecutivo (no está en la base de datos). Al reiniciar el servicio queda vacía y se acepta su
     * token hasta que vuelva a iniciar sesión.
     */
    private volatile String sesionEjecutivo;

    @Value("${seguridad.ejecutivo.usuario:ejecutivo}")
    private String ejecutivoUsuario;

    @Value("${seguridad.ejecutivo.password:}")
    private String ejecutivoPassword;

    @Override
    // Los intentos fallidos y el bloqueo se guardan aunque la contraseña sea incorrecta
    @Transactional(noRollbackFor = CredencialesInvalidasException.class)
    public LoginResponse login(LoginRequest request) {
        if (request == null || request.getUsername() == null || request.getUsername().isBlank()) {
            throw new ValidacionNegocioException("El nombre de usuario es obligatorio");
        }

        String rawUsername = request.getUsername().trim();
        int bandera = request.getBandera() != null ? request.getBandera() : 1;
        log.info("Intento de inicio de sesión para el usuario: {}, Bandera: {}", rawUsername, bandera);

        if (bandera != 1 && bandera != 2) {
            throw new ValidacionNegocioException("Bandera de autenticación no soportada: " + bandera + ". Use 1 = Contraseña, 2 = Biométrico Face ID");
        }

        if (esLoginEjecutivo(rawUsername)) {
            return loginEjecutivo(request, bandera);
        }

        LoginEntity loginEntity = buscarLogin(rawUsername)
                .orElseThrow(() -> {
                    log.warn("Inicio de sesión fallido: usuario no registrado ({})", rawUsername);
                    return new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS);
                });

        validarNoBloqueado(loginEntity);
        if (bandera == 1) {
            autenticarConContrasena(request, loginEntity, rawUsername);
        } else {
            autenticarConFaceId(request, loginEntity, rawUsername);
        }
        loginEntity.setIntentosFallidos(0);
        loginEntity.setBloqueadoHasta(null);

        UsuarioEntity usuario = loginEntity.getUsuario();
        validarClienteActivo(usuario);

        if (exigirCorreoVerificado && usuario != null && !Boolean.TRUE.equals(usuario.getCorreoVerificado())) {
            log.info("Credenciales válidas para {}, pero falta confirmar el correo", rawUsername);
            loginRepository.save(loginEntity);
            return respuestaDesafio(codigoVerificacion.iniciarVerificacionCorreo(loginEntity, rawUsername), rawUsername);
        }
        return emitirSesion(loginEntity, rawUsername);
    }

    @Override
    @Transactional
    public LoginResponse iniciarVerificacionRegistro(String username) {
        if (!exigirCorreoVerificado) {
            return null;
        }
        LoginEntity loginEntity = buscarLogin(username.trim())
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS));
        return respuestaDesafio(codigoVerificacion.iniciarVerificacionCorreo(loginEntity, username.trim()), username.trim());
    }

    @Override
    @Transactional(noRollbackFor = CredencialesInvalidasException.class)
    public LoginResponse verificarCorreo(String desafioId, String codigo) {
        CodigoVerificacionService.Verificado verificado = codigoVerificacion.verificarCorreo(desafioId, codigo);
        // El cliente pudo ser dado de baja entre el registro y la confirmación
        validarClienteActivo(verificado.login().getUsuario());
        return emitirSesion(verificado.login(), verificado.usuarioLogin());
    }

    @Override
    @Transactional
    public LoginResponse reenviarCodigoCorreo(String desafioId) {
        return respuestaDesafio(codigoVerificacion.reenviarVerificacionCorreo(desafioId), null);
    }

    /** Tras varias contraseñas incorrectas seguidas el acceso se bloquea unos minutos (contra fuerza bruta). */
    private void validarNoBloqueado(LoginEntity loginEntity) {
        OffsetDateTime hasta = loginEntity.getBloqueadoHasta();
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        if (hasta != null && hasta.isAfter(ahora)) {
            long minutos = Math.max(1, (Duration.between(ahora, hasta).getSeconds() + 59) / 60);
            throw new CredencialesInvalidasException(String.format(
                    "Por seguridad bloqueamos el acceso por varios intentos fallidos; intenta de nuevo en %d minutos", minutos));
        }
    }

    private void registrarIntentoFallido(LoginEntity loginEntity) {
        int intentos = (loginEntity.getIntentosFallidos() != null ? loginEntity.getIntentosFallidos() : 0) + 1;
        if (intentos >= intentosMaximos) {
            loginEntity.setIntentosFallidos(0);
            loginEntity.setBloqueadoHasta(OffsetDateTime.now(clock).plusMinutes(minutosBloqueo));
            log.warn("Acceso del cliente {} bloqueado {} minutos por {} intentos fallidos",
                    loginEntity.getUsuario() != null ? loginEntity.getUsuario().getId() : null, minutosBloqueo, intentos);
        } else {
            loginEntity.setIntentosFallidos(intentos);
        }
        loginRepository.save(loginEntity);
    }

    private LoginResponse emitirSesion(LoginEntity loginEntity, String rawUsername) {
        UsuarioEntity usuario = loginEntity.getUsuario();
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        int timeout = timeoutDe(loginEntity);

        // Sesión única: una sesión nueva reemplaza a la anterior (el token de otro dispositivo deja de servir)
        String sesionId = UUID.randomUUID().toString();
        loginEntity.setSesionActiva(true);
        loginEntity.setSesionId(sesionId);
        loginEntity.setUltimaActividad(ahora);
        loginRepository.save(loginEntity);

        Long clienteId = usuario != null ? usuario.getId() : null;
        String token = jwtService.generarToken(new UsuarioAutenticado(clienteId, rawUsername, RolEnum.CLIENTE), sesionId);
        log.info("Inicio de sesión exitoso para usuario: {}. Sesión activa = true", rawUsername);

        return LoginResponse.builder()
                .usuarioId(clienteId)
                .username(rawUsername)
                .rol(RolEnum.CLIENTE.name())
                .sesionActiva(true)
                .tiempoInactividadSegundos(timeout)
                .segundosRestantesInactividad((long) timeout)
                .ultimaActividad(ahora.toLocalDate())
                .token(token)
                .tipoToken(TIPO_TOKEN)
                .expiraEnSegundos(jwtService.getExpiracionSegundos())
                .dosFactoresActivo(Boolean.TRUE.equals(loginEntity.getTotpActivo()))
                .requiereCodigo(false)
                .build();
    }

    private static LoginResponse respuestaDesafio(CodigoVerificacionService.Desafio desafio, String username) {
        return LoginResponse.builder()
                .username(username)
                .rol(RolEnum.CLIENTE.name())
                .sesionActiva(false)
                .requiereCodigo(true)
                .desafioId(desafio.id())
                .metodoVerificacion(CodigoVerificacionService.METODO_CORREO)
                .destinoCodigo(desafio.destino())
                .codigoExpiraEnSegundos(desafio.expiraEnSegundos())
                .reenvioDisponibleEnSegundos(desafio.reenvioEnSegundos())
                .build();
    }

    @Override
    @Transactional
    public LoginResponse verificarEstadoSesion(String username, Integer tiempoInactividadSegundos) {
        log.debug("Verificando estado de sesión para usuario: {}", username);
        LoginEntity loginEntity = buscarLogin(username.trim())
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS));
        return verificarSesion(loginEntity, username, tiempoInactividadSegundos);
    }

    @Override
    @Transactional
    public LoginResponse verificarEstadoSesion(UsuarioAutenticado usuario, Integer tiempoInactividadSegundos) {
        if (usuario.esEjecutivo()) {
            return respuestaEjecutivo(true);
        }
        LoginEntity loginEntity = loginRepository.findByUsuarioId(usuario.clienteId())
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS));
        return verificarSesion(loginEntity, usuario.username(), tiempoInactividadSegundos);
    }

    @Override
    @Transactional
    public LoginResponse logout(String username) {
        log.info("Cerrando sesión para usuario: {}", username);
        LoginEntity loginEntity = buscarLogin(username.trim())
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS));
        return cerrarSesion(loginEntity, username);
    }

    @Override
    @Transactional
    public LoginResponse logout(UsuarioAutenticado usuario) {
        if (usuario.esEjecutivo()) {
            sesionEjecutivo = null;
            return respuestaEjecutivo(false);
        }
        log.info("Cerrando sesión para usuario: {}", usuario.username());
        LoginEntity loginEntity = loginRepository.findByUsuarioId(usuario.clienteId())
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS));
        return cerrarSesion(loginEntity, usuario.username());
    }

    @Override
    @Transactional
    public void validarSesionToken(Long clienteId, String sesionId) {
        LoginEntity loginEntity = loginRepository.findConUsuarioByUsuarioId(clienteId)
                .orElseThrow(() -> new CredencialesInvalidasException("El usuario del token ya no existe"));

        if (Boolean.FALSE.equals(loginEntity.getUsuario().getActivo())) {
            throw new SesionExpiradaException("El cliente fue dado de baja; el token ya no es válido");
        }
        if (!Boolean.TRUE.equals(loginEntity.getSesionActiva())) {
            throw new SesionExpiradaException("La sesión fue cerrada o expiró. Inicie sesión nuevamente en POST /api/v1/auth/login");
        }
        if (loginEntity.getSesionId() != null && !loginEntity.getSesionId().equals(sesionId)) {
            log.info("Token de una sesión anterior del cliente {} rechazado: inició sesión en otro dispositivo", clienteId);
            throw new SesionExpiradaException(MENSAJE_OTRO_DISPOSITIVO);
        }

        int limiteSegundos = timeoutDe(loginEntity);
        long segundosInactivo = segundosInactivo(loginEntity);
        if (segundosInactivo > limiteSegundos) {
            loginEntity.setSesionActiva(false);
            loginRepository.save(loginEntity);
            throw new SesionExpiradaException(String.format(
                    "La sesión ha expirado por inactividad (%d segundos transcurridos, límite permitido: %d segundos)",
                    segundosInactivo, limiteSegundos));
        }

        loginEntity.setUltimaActividad(OffsetDateTime.now(clock));
        loginRepository.save(loginEntity);
    }

    // ─────────────────────────────
    // MÉTODOS PRIVADOS
    // ─────────────────────────────

    private Optional<LoginEntity> buscarLogin(String rawUsername) {
        Optional<LoginEntity> optLogin = loginRepository.findByUsernameHash(cryptoService.hashBusqueda(rawUsername));
        if (optLogin.isPresent()) {
            return optLogin;
        }
        // Permite iniciar sesión con el correo o la CURP del cliente además del nombre de usuario
        Optional<UsuarioEntity> optUser = usuarioRepository.findByCorreo(rawUsername.toLowerCase());
        if (optUser.isEmpty()) {
            optUser = usuarioRepository.findByCurp(rawUsername.toUpperCase());
        }
        return optUser.map(UsuarioEntity::getLogin);
    }

    private LoginResponse verificarSesion(LoginEntity loginEntity, String username, Integer tiempoInactividadSegundos) {
        if (Boolean.FALSE.equals(loginEntity.getSesionActiva())) {
            log.warn("Intento de acceso con sesión inactiva para el usuario: {}", username);
            throw new SesionExpiradaException("La sesión no se encuentra activa");
        }

        int limiteSegundos = (tiempoInactividadSegundos != null && tiempoInactividadSegundos > 0)
                ? tiempoInactividadSegundos
                : timeoutDe(loginEntity);

        long segundosInactivo = segundosInactivo(loginEntity);

        if (segundosInactivo > limiteSegundos) {
            log.warn("Sesión expirada para usuario: {}. Inactividad: {}s (Límite: {}s)", username, segundosInactivo, limiteSegundos);
            loginEntity.setSesionActiva(false);
            loginRepository.save(loginEntity);
            throw new SesionExpiradaException(
                    String.format("La sesión ha expirado por inactividad (%d segundos transcurridos, límite permitido: %d segundos)",
                            segundosInactivo, limiteSegundos)
            );
        }

        OffsetDateTime ahora = OffsetDateTime.now(clock);
        loginEntity.setUltimaActividad(ahora);
        loginRepository.save(loginEntity);

        long segundosRestantes = Math.max(0, limiteSegundos - segundosInactivo);

        return LoginResponse.builder()
                .usuarioId(loginEntity.getUsuario() != null ? loginEntity.getUsuario().getId() : null)
                .username(username)
                .rol(RolEnum.CLIENTE.name())
                .sesionActiva(true)
                .tiempoInactividadSegundos(limiteSegundos)
                .segundosRestantesInactividad(segundosRestantes)
                .ultimaActividad(ahora.toLocalDate())
                .dosFactoresActivo(Boolean.TRUE.equals(loginEntity.getTotpActivo()))
                .build();
    }

    @Override
    public void validarSesionEjecutivo(String sesionId) {
        String vigente = sesionEjecutivo;
        if (vigente != null && !vigente.equals(sesionId)) {
            log.info("Token de una sesión anterior del ejecutivo rechazado: inició sesión en otro dispositivo");
            throw new SesionExpiradaException(MENSAJE_OTRO_DISPOSITIVO);
        }
    }

    private LoginResponse cerrarSesion(LoginEntity loginEntity, String username) {
        loginEntity.setSesionActiva(false);
        loginEntity.setSesionId(null);
        loginRepository.save(loginEntity);
        log.info("Sesión cerrada exitosamente para usuario: {}", username);

        return LoginResponse.builder()
                .usuarioId(loginEntity.getUsuario() != null ? loginEntity.getUsuario().getId() : null)
                .username(username)
                .sesionActiva(false)
                .tiempoInactividadSegundos(loginEntity.getTiempoInactividadSegundos())
                .segundosRestantesInactividad(0L)
                .ultimaActividad(loginEntity.getUltimaActividad() != null ? loginEntity.getUltimaActividad().toLocalDate() : null)
                .build();
    }

    private long segundosInactivo(LoginEntity loginEntity) {
        OffsetDateTime ultimaActividad = loginEntity.getUltimaActividad() != null
                ? loginEntity.getUltimaActividad()
                : loginEntity.getFechaCreacion();
        return ultimaActividad != null ? Duration.between(ultimaActividad, OffsetDateTime.now(clock)).getSeconds() : 0L;
    }

    /** Bandera 1: contraseña. Los hashes SHA-256 heredados se migran a BCrypt al iniciar sesión. */
    private void autenticarConContrasena(LoginRequest request, LoginEntity loginEntity, String rawUsername) {
        if (request.getPassword() == null || request.getPassword().isBlank()) {
            throw new ValidacionNegocioException("La contraseña es obligatoria para la bandera 1 (Contraseña)");
        }
        if (!cryptoService.verifyPassword(request.getPassword(), loginEntity.getPasswordHash())) {
            log.warn("Contraseña incorrecta para el usuario: {}", rawUsername);
            registrarIntentoFallido(loginEntity);
            throw new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS);
        }
        if (cryptoService.requiereMigracionHash(loginEntity.getPasswordHash())) {
            loginEntity.setPasswordHash(cryptoService.hashPassword(request.getPassword()));
            log.info("Hash de contraseña migrado a BCrypt para el usuario: {}", rawUsername);
        }
    }

    /** Bandera 2: Face ID biométrico contra la precisión registrada. */
    private void autenticarConFaceId(LoginRequest request, LoginEntity loginEntity, String rawUsername) {
        if (request.getFaceIdBiometrico() == null) {
            throw new ValidacionNegocioException("El identificador faceIdBiometrico es obligatorio para la bandera 2 (Biométrico Face ID)");
        }
        BigDecimal registeredPrecision = loginEntity.getDatosBiometricosPrecision();
        if (registeredPrecision == null) {
            log.warn("Intento de Face ID para usuario sin biometría registrada: {}", rawUsername);
            throw new CredencialesInvalidasException("El usuario no tiene un Face ID registrado; inicie sesión con contraseña (bandera 1)");
        }
        if (registeredPrecision.compareTo(BigDecimal.valueOf(request.getFaceIdBiometrico())) != 0) {
            log.warn("Fallo de coincidencia Face ID biométrico para el usuario: {}", rawUsername);
            registrarIntentoFallido(loginEntity);
            throw new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS);
        }
        log.info("Autenticación biométrica Face ID exitosa para usuario: {}", rawUsername);
    }

    private static void validarClienteActivo(UsuarioEntity usuario) {
        if (usuario != null && Boolean.FALSE.equals(usuario.getActivo())) {
            log.warn("Inicio de sesión rechazado: el cliente {} está dado de baja", usuario.getId());
            throw new CredencialesInvalidasException("El cliente se encuentra dado de baja y no puede iniciar sesión");
        }
    }

    private int timeoutDe(LoginEntity loginEntity) {
        return loginEntity.getTiempoInactividadSegundos() != null ? loginEntity.getTiempoInactividadSegundos() : defaultTimeout();
    }

    private int defaultTimeout() {
        return defaultTimeoutSeconds != null ? defaultTimeoutSeconds : 300;
    }

    private boolean esLoginEjecutivo(String rawUsername) {
        return ejecutivoPassword != null && !ejecutivoPassword.isBlank()
                && ejecutivoUsuario != null && ejecutivoUsuario.equalsIgnoreCase(rawUsername);
    }

    private LoginResponse loginEjecutivo(LoginRequest request, int bandera) {
        if (bandera != 1) {
            throw new ValidacionNegocioException("El ejecutivo solo puede iniciar sesión con contraseña (bandera 1)");
        }
        if (request.getPassword() == null || request.getPassword().isBlank()) {
            throw new ValidacionNegocioException("La contraseña es obligatoria para la bandera 1 (Contraseña)");
        }
        // Comparación en tiempo constante sobre los digest para no filtrar información por tiempos de respuesta
        if (!MessageDigest.isEqual(sha256(request.getPassword()), sha256(ejecutivoPassword))) {
            log.warn("Contraseña incorrecta para el usuario ejecutivo");
            throw new CredencialesInvalidasException(MENSAJE_CREDENCIALES_INVALIDAS);
        }
        String sesionId = UUID.randomUUID().toString();
        sesionEjecutivo = sesionId;
        String token = jwtService.generarToken(new UsuarioAutenticado(null, ejecutivoUsuario, RolEnum.EJECUTIVO), sesionId);
        log.info("Inicio de sesión exitoso para el ejecutivo: {}", ejecutivoUsuario);

        LoginResponse response = respuestaEjecutivo(true);
        response.setToken(token);
        response.setTipoToken(TIPO_TOKEN);
        response.setExpiraEnSegundos(jwtService.getExpiracionSegundos());
        return response;
    }

    private LoginResponse respuestaEjecutivo(boolean sesionActiva) {
        return LoginResponse.builder()
                .username(ejecutivoUsuario)
                .rol(RolEnum.EJECUTIVO.name())
                .sesionActiva(sesionActiva)
                .build();
    }

    private static byte[] sha256(String valor) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
