package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.correo.CorreoNoEnviadoException;
import com.proyecto.servicios.correo.EnvioCorreo;
import com.proyecto.servicios.correo.MensajeCorreo;
import com.proyecto.servicios.correo.PlantillasCorreo;
import com.proyecto.servicios.correo.RegistroEnvioCorreo;
import com.proyecto.servicios.entity.cliente.DesafioLoginEntity;
import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.repositorys.cliente.DesafioLoginRepository;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.service.CodigoVerificacionService;
import com.proyecto.servicios.util.CryptoService;
import com.proyecto.servicios.util.FormatoTicket;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Códigos de verificación enviados por correo para confirmar el correo del cliente y autorizar sus pagos.
 *
 * <ul>
 *   <li>6 dígitos aleatorios ({@link SecureRandom}); solo se guarda su HMAC ligado al id del código.</li>
 *   <li>Vencen a los {@code seguridad.codigo.vigencia-minutos} (5) y se aceptan una sola vez.</li>
 *   <li>Máximo {@code intentos-maximos} (5) códigos incorrectos por código.</li>
 *   <li>Reenvío con espera de {@code espera-reenvio-segundos} (60) y como máximo {@code envios-maximos} (5).</li>
 *   <li>El código de un pago queda ligado al cliente, producto y monto (HMAC): no sirve para otro cargo.</li>
 * </ul>
 *
 * @author Equipo de Desarrollo
 * @version 2.0
 */
@Slf4j
@Service
public class CodigoVerificacionServiceImpl implements CodigoVerificacionService {

    static final String MENSAJE_CODIGO_VENCIDO = "El código de verificación expiró o ya no es válido; pide uno nuevo";

    private final DesafioLoginRepository desafioRepository;
    private final LoginRepository loginRepository;
    private final CryptoService cryptoService;
    private final EnvioCorreo envioCorreo;
    private final Clock clock;
    private final SecureRandom aleatorio = new SecureRandom();

    private final long vigenciaMinutos;
    private final int intentosMaximos;
    private final long esperaReenvioSegundos;
    private final int enviosMaximos;

    public CodigoVerificacionServiceImpl(DesafioLoginRepository desafioRepository,
                                         LoginRepository loginRepository,
                                         CryptoService cryptoService,
                                         EnvioCorreo envioCorreo,
                                         Clock clock,
                                         @Value("${seguridad.codigo.vigencia-minutos:5}") long vigenciaMinutos,
                                         @Value("${seguridad.codigo.intentos-maximos:5}") int intentosMaximos,
                                         @Value("${seguridad.codigo.espera-reenvio-segundos:60}") long esperaReenvioSegundos,
                                         @Value("${seguridad.codigo.envios-maximos:5}") int enviosMaximos) {
        this.desafioRepository = desafioRepository;
        this.loginRepository = loginRepository;
        this.cryptoService = cryptoService;
        this.envioCorreo = envioCorreo;
        this.clock = clock;
        this.vigenciaMinutos = vigenciaMinutos;
        this.intentosMaximos = intentosMaximos;
        this.esperaReenvioSegundos = esperaReenvioSegundos;
        this.enviosMaximos = enviosMaximos;
    }

    // ───────────────────────────── Confirmación del correo ─────────────────────────────

    @Override
    @Transactional
    public Desafio iniciarVerificacionCorreo(LoginEntity login, String usuarioLogin) {
        UsuarioEntity usuario = login.getUsuario();
        exigirCorreo(usuario);
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        // Varios inicios de sesión seguidos no deben llenar el correo de códigos
        Optional<DesafioLoginEntity> reciente = pendiente(usuario.getId(), PROPOSITO_REGISTRO, ahora)
                .filter(d -> segundosParaReenvio(d, ahora) > 0);
        if (reciente.isPresent()) {
            return respuesta(reciente.get(), usuario, ahora);
        }
        String codigo = generarCodigo();
        DesafioLoginEntity desafio = crear(usuario.getId(), usuarioLogin, PROPOSITO_REGISTRO, null, codigo, ahora);
        enviar(PlantillasCorreo.codigoRegistro(usuario.getCorreo(), usuario.getNombre(), codigo, vigenciaMinutos), usuario);
        log.info("Código de confirmación de correo enviado al cliente {}", usuario.getId());
        return respuesta(desafio, usuario, ahora);
    }

    @Override
    @Transactional(noRollbackFor = CredencialesInvalidasException.class)
    public Verificado verificarCorreo(String desafioId, String codigo) {
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        DesafioLoginEntity desafio = desafioRepository.findById(desafioId)
                .filter(d -> PROPOSITO_REGISTRO.equals(d.getProposito()) && vigente(d, ahora))
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CODIGO_VENCIDO));
        LoginEntity login = loginRepository.findConUsuarioByUsuarioId(desafio.getUsuarioId())
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CODIGO_VENCIDO));
        if (!coincide(desafio, codigo)) {
            int restantes = registrarIntentoFallido(desafio);
            throw new CredencialesInvalidasException(restantes > 0
                    ? String.format("El código es incorrecto; te quedan %d intentos", restantes)
                    : "Se agotaron los intentos de este código; pide uno nuevo");
        }
        desafio.setUsado(true);
        desafioRepository.save(desafio);
        login.getUsuario().setCorreoVerificado(true);
        log.info("Correo del cliente {} confirmado", desafio.getUsuarioId());
        return new Verificado(login, desafio.getUsuarioLogin());
    }

    @Override
    @Transactional
    public Desafio reenviarVerificacionCorreo(String desafioId) {
        DesafioLoginEntity desafio = desafioRepository.findById(desafioId)
                .filter(d -> PROPOSITO_REGISTRO.equals(d.getProposito()))
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CODIGO_VENCIDO));
        return reenviar(desafio, (usuario, codigo) ->
                PlantillasCorreo.codigoRegistro(usuario.getCorreo(), usuario.getNombre(), codigo, vigenciaMinutos));
    }

    // ───────────────────────────── Autorización de pagos ─────────────────────────────

    @Override
    @Transactional
    public Desafio iniciarPago(Long clienteId, Long idProducto, BigDecimal monto, String concepto) {
        LoginEntity login = loginRepository.findConUsuarioByUsuarioId(clienteId)
                .orElseThrow(() -> new CredencialesInvalidasException("El cliente no tiene credenciales registradas"));
        UsuarioEntity usuario = login.getUsuario();
        exigirCorreo(usuario);
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        String detalle = detallePago(clienteId, idProducto, monto);
        Optional<DesafioLoginEntity> anterior = pendiente(clienteId, PROPOSITO_PAGO, ahora);
        if (anterior.isPresent()) {
            if (detalle.equals(anterior.get().getDetalleHash())) {
                // Mismo pago (ej. volvió a la pantalla de confirmación): sigue sirviendo el código ya enviado
                return respuesta(anterior.get(), usuario, ahora);
            }
            anterior.get().setUsado(true);
            desafioRepository.save(anterior.get());
        }
        String codigo = generarCodigo();
        DesafioLoginEntity desafio = crear(clienteId, usuario.getCorreo(), PROPOSITO_PAGO, detalle, codigo, ahora);
        enviar(PlantillasCorreo.codigoPago(usuario.getCorreo(), usuario.getNombre(), codigo, concepto,
                FormatoTicket.moneda(monto), vigenciaMinutos), usuario);
        log.info("Código de autorización de pago enviado al cliente {}", clienteId);
        return respuesta(desafio, usuario, ahora);
    }

    @Override
    @Transactional
    public Desafio reenviarPago(Long clienteId, String desafioId) {
        DesafioLoginEntity desafio = desafioRepository.findById(desafioId)
                .filter(d -> PROPOSITO_PAGO.equals(d.getProposito()) && d.getUsuarioId().equals(clienteId))
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CODIGO_VENCIDO));
        return reenviar(desafio, (usuario, codigo) -> PlantillasCorreo.codigoPago(usuario.getCorreo(), usuario.getNombre(),
                codigo, "tu pago", "el monto que estás autorizando", vigenciaMinutos));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean verificarPago(Long clienteId, String desafioId, String codigo, Long idProducto, BigDecimal monto) {
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        String detalle = detallePago(clienteId, idProducto, monto);
        Optional<DesafioLoginEntity> encontrado = desafioRepository.findById(desafioId)
                .filter(d -> PROPOSITO_PAGO.equals(d.getProposito()) && d.getUsuarioId().equals(clienteId)
                        && detalle.equals(d.getDetalleHash()) && vigente(d, ahora));
        if (encontrado.isEmpty()) {
            return false;
        }
        DesafioLoginEntity desafio = encontrado.get();
        if (!coincide(desafio, codigo)) {
            registrarIntentoFallido(desafio);
            return false;
        }
        desafio.setUsado(true);
        desafioRepository.save(desafio);
        return true;
    }

    // ───────────────────────────── Comunes ─────────────────────────────

    private Desafio reenviar(DesafioLoginEntity desafio, java.util.function.BiFunction<UsuarioEntity, String, MensajeCorreo> plantilla) {
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        if (desafio.isUsado() || desafio.getIntentos() >= intentosMaximos) {
            throw new CredencialesInvalidasException(MENSAJE_CODIGO_VENCIDO);
        }
        long espera = segundosParaReenvio(desafio, ahora);
        if (espera > 0) {
            throw new ValidacionNegocioException(String.format("Espera %d segundos para pedir otro código", espera));
        }
        if (desafio.getEnvios() >= enviosMaximos) {
            throw new ValidacionNegocioException("Ya se enviaron demasiados códigos; intenta de nuevo más tarde");
        }
        UsuarioEntity usuario = loginRepository.findConUsuarioByUsuarioId(desafio.getUsuarioId())
                .map(LoginEntity::getUsuario)
                .orElseThrow(() -> new CredencialesInvalidasException(MENSAJE_CODIGO_VENCIDO));
        String codigo = generarCodigo();
        desafio.setCodigoHash(hash(desafio.getId(), codigo));
        desafio.setEnvios(desafio.getEnvios() + 1);
        desafio.setIntentos(0);
        desafio.setExpiraEn(ahora.plusMinutes(vigenciaMinutos));
        desafio.setUltimoEnvio(ahora);
        desafioRepository.save(desafio);
        enviar(plantilla.apply(usuario, codigo), usuario);
        return respuesta(desafio, usuario, ahora);
    }

    private DesafioLoginEntity crear(Long usuarioId, String usuarioLogin, String proposito, String detalleHash, String codigo,
                                     OffsetDateTime ahora) {
        String id = UUID.randomUUID().toString();
        return desafioRepository.save(DesafioLoginEntity.builder()
                .id(id)
                .usuarioId(usuarioId)
                .usuarioLogin(usuarioLogin)
                .codigoHash(hash(id, codigo))
                .metodo(METODO_CORREO)
                .proposito(proposito)
                .detalleHash(detalleHash)
                .intentos(0)
                .envios(1)
                .usado(false)
                .expiraEn(ahora.plusMinutes(vigenciaMinutos))
                .ultimoEnvio(ahora)
                .fechaCreacion(ahora)
                .build());
    }

    private Optional<DesafioLoginEntity> pendiente(Long usuarioId, String proposito, OffsetDateTime ahora) {
        return desafioRepository.findFirstByUsuarioIdAndPropositoAndUsadoFalseOrderByFechaCreacionDesc(usuarioId, proposito)
                .filter(d -> vigente(d, ahora));
    }

    private boolean vigente(DesafioLoginEntity d, OffsetDateTime ahora) {
        return !d.isUsado() && d.getIntentos() < intentosMaximos && d.getExpiraEn().isAfter(ahora);
    }

    private int registrarIntentoFallido(DesafioLoginEntity desafio) {
        desafio.setIntentos(desafio.getIntentos() + 1);
        desafioRepository.save(desafio);
        int restantes = Math.max(0, intentosMaximos - desafio.getIntentos());
        log.warn("Código de {} incorrecto para el cliente {} ({} intentos restantes)", desafio.getProposito(),
                desafio.getUsuarioId(), restantes);
        return restantes;
    }

    private boolean coincide(DesafioLoginEntity desafio, String codigo) {
        if (codigo == null || !codigo.matches("\\d{6}")) {
            return false;
        }
        return MessageDigest.isEqual(desafio.getCodigoHash().getBytes(StandardCharsets.US_ASCII),
                hash(desafio.getId(), codigo).getBytes(StandardCharsets.US_ASCII));
    }

    private static void exigirCorreo(UsuarioEntity usuario) {
        if (usuario == null || usuario.getCorreo() == null || usuario.getCorreo().isBlank()) {
            throw new ValidacionNegocioException("Tu cuenta no tiene un correo registrado para enviarte el código; "
                    + "actualízalo con un ejecutivo");
        }
    }

    private void enviar(MensajeCorreo mensaje, UsuarioEntity usuario) {
        try {
            envioCorreo.enviar(mensaje);
        } catch (CorreoNoEnviadoException e) {
            log.error("No se pudo enviar el código al cliente {}: {}", usuario.getId(), e.getMessage());
            throw new ExternalServiceException("No fue posible enviar el código a tu correo; intenta de nuevo en unos "
                    + "minutos", e, 503);
        }
    }

    private Desafio respuesta(DesafioLoginEntity desafio, UsuarioEntity usuario, OffsetDateTime ahora) {
        return new Desafio(desafio.getId(), RegistroEnvioCorreo.enmascarar(usuario.getCorreo()),
                Math.max(0, Duration.between(ahora, desafio.getExpiraEn()).toSeconds()), segundosParaReenvio(desafio, ahora));
    }

    private long segundosParaReenvio(DesafioLoginEntity desafio, OffsetDateTime ahora) {
        return Math.max(0, Duration.between(ahora, desafio.getUltimoEnvio().plusSeconds(esperaReenvioSegundos)).toSeconds());
    }

    private String generarCodigo() {
        return String.format("%06d", aleatorio.nextInt(1_000_000));
    }

    /** HMAC ligado al código: el mismo número en otro código produce otro valor. */
    private String hash(String desafioId, String codigo) {
        return cryptoService.hashBusqueda(desafioId + ":" + codigo);
    }

    /** HMAC del cliente, producto y monto (a centavos) que autoriza el código. */
    private String detallePago(Long clienteId, Long idProducto, BigDecimal monto) {
        String centavos = monto == null ? "" : monto.setScale(2, RoundingMode.HALF_UP).toPlainString();
        return cryptoService.hashBusqueda("pago:" + clienteId + ":" + idProducto + ":" + centavos);
    }
}
