package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.correo.ValidadorDominioCorreo;
import com.proyecto.servicios.entity.cliente.CuentaEntity;
import com.proyecto.servicios.entity.cliente.DomicilioEntity;
import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.SaldoEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.enums.EstadoCivilEnum;
import com.proyecto.servicios.enums.SexoEnum;
import com.proyecto.servicios.exception.ClienteNoEncontradoException;
import com.proyecto.servicios.exception.CorreoDuplicadoException;
import com.proyecto.servicios.exception.CurpDuplicadaException;
import com.proyecto.servicios.exception.RfcDuplicadoException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.mapper.ClienteMapper;
import com.proyecto.servicios.model.cliente.dto.AutenticacionDTO;
import com.proyecto.servicios.model.cliente.dto.DatosContactoDTO;
import com.proyecto.servicios.model.cliente.dto.DatosPersonalesDTO;
import com.proyecto.servicios.model.cliente.dto.DomicilioDTO;
import com.proyecto.servicios.model.cliente.dto.InformacionFinancieraDTO;
import com.proyecto.servicios.model.cliente.request.LayawayClienteRequest;
import com.proyecto.servicios.model.cliente.response.ClienteResponse;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.util.CryptoService;
import com.proyecto.servicios.util.PatronesValidacion;
import com.proyecto.servicios.service.LayawayClienteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Implementación del servicio unificado de clientes (Layaway).
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LayawayClienteServiceImpl implements LayawayClienteService {

    private static final Pattern PATRON_SOLO_LETRAS = Pattern.compile("^[a-zA-ZáéíóúÁÉÍÓÚñÑüÜ\\s]+$");
    private static final Pattern PATRON_CORREO = Pattern.compile(PatronesValidacion.CORREO);
    private static final int MINIMO_NOMBRE = 2;
    private static final int MINIMO_APELLIDO = 3;
    private static final Pattern PATRON_TELEFONO = Pattern.compile("^\\d{10}$");
    private static final Pattern PATRON_CODIGO_POSTAL = Pattern.compile("^\\d{5}$");
    private static final String CODIGO_POSTAL_DEFECTO = "00000";
    private static final LocalDate FECHA_NACIMIENTO_DEFECTO = LocalDate.of(1990, 1, 1);
    private static final int EDAD_MINIMA = 18;

    private final UsuarioRepository usuarioRepository;
    private final CryptoService cryptoService;
    private final ClienteMapper clienteMapper;
    private final ValidadorDominioCorreo validadorDominioCorreo;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Zona de las fechas de calendario (mayoría de edad), la misma que usa el alta de clientes. */
    @Value("${app.zona-horaria:America/Mexico_City}")
    private ZoneId zonaHoraria;

    /** Datos del alta ya descifrados, normalizados y validados. */
    private record DatosRegistro(String curp, String rfc, String correo, String nombre, String segundoNombre,
                                 String apellidoPaterno, String apellidoMaterno, String telefonoMovil, String codigoPostal) {
    }

    @Override
    @Transactional
    public ClienteResponse procesarOperacionCliente(LayawayClienteRequest request) {
        if (request == null || request.getBandera() == null) {
            throw new ValidacionNegocioException("La bandera de operación es obligatoria (1 = Insertar, 2 = Actualizar, 3 = Eliminar)");
        }

        log.info("Procesando LayawayCliente con bandera: {}, clienteId: {}", request.getBandera(), request.getClienteId());

        return switch (request.getBandera()) {
            case 1 -> registrarCliente(request);
            case 2 -> actualizarCliente(request);
            case 3 -> eliminarCliente(request);
            default -> throw new ValidacionNegocioException(
                    "Bandera no soportada: " + request.getBandera() + ". Banderas válidas: 1 (Insertar), 2 (Actualizar), 3 (Eliminar/Baja Lógica)"
            );
        };
    }

    // ─────────────────────────────
    // BANDERA 1: ALTA
    // ─────────────────────────────

    /**
     * Bandera 1: Registro completo y creación automática de cuenta bancaria.
     */
    private ClienteResponse registrarCliente(LayawayClienteRequest request) {
        DatosPersonalesDTO dp = request.getDatosPersonales();
        if (dp == null) {
            throw new ValidacionNegocioException("El objeto datosPersonales es obligatorio para la bandera 1 (Insertar)");
        }
        DatosRegistro datos = leerYValidarDatos(dp, request.getDatosContacto(), request.getDomicilio());

        UsuarioEntity usuario = construirUsuario(dp, request, datos);
        asignarDomicilio(usuario, request.getDomicilio(), datos.codigoPostal());
        String numeroCuenta = asignarCuenta(usuario);
        usuario.setLogin(construirLogin(usuario, request.getAutenticacion(), dp, datos));

        UsuarioEntity saved = usuarioRepository.save(usuario);
        log.info("Cliente registrado con éxito ID: {}, Cuenta: {}", saved.getId(), numeroCuenta);

        return clienteMapper.entityToResponse(saved);
    }

    /** Descifra (si viene cifrado), normaliza y valida los datos del alta en el mismo orden que se reportan los errores. */
    private DatosRegistro leerYValidarDatos(DatosPersonalesDTO dp, DatosContactoDTO dc, DomicilioDTO dom) {
        String curp = descifrar(dp.getCurp(), "").toUpperCase();
        String rfc = descifrar(dp.getRfc(), "").toUpperCase();
        String correo = dc != null ? descifrar(dc.getCorreo(), "").toLowerCase() : "";

        validarIdentificadores(curp, rfc, correo);
        validarFechaNacimiento(fechaNacimiento(dp));
        validarDuplicados(curp, rfc, correo);
        if (!correo.isBlank()) {
            validadorDominioCorreo.validar(correo);
        }

        String nombre = descifrar(dp.getNombre(), "");
        String segundoNombre = descifrar(dp.getSegundoNombre(), null);
        String apellidoPaterno = descifrar(dp.getApellidoPaterno(), "");
        String apellidoMaterno = descifrar(dp.getApellidoMaterno(), "");

        validarSoloLetras(nombre, true, "El nombre es obligatorio y solo debe contener letras y espacios");
        validarSoloLetras(segundoNombre, false, "El segundo nombre solo debe contener letras y espacios");
        validarSoloLetras(apellidoPaterno, true, "El apellido paterno es obligatorio y solo debe contener letras y espacios");
        validarSoloLetras(apellidoMaterno, true, "El apellido materno es obligatorio y solo debe contener letras y espacios");
        validarLongitud(nombre, MINIMO_NOMBRE, "El nombre");
        validarLongitud(apellidoPaterno, MINIMO_APELLIDO, "El apellido paterno");
        validarLongitud(apellidoMaterno, MINIMO_APELLIDO, "El apellido materno");

        String telMovil = dc != null ? descifrar(dc.getTelefonoMovil(), "") : "";
        if (!telMovil.isBlank() && !PATRON_TELEFONO.matcher(telMovil).matches()) {
            throw new ValidacionNegocioException("El teléfono móvil '" + telMovil + "' no es válido. Debe contener exactamente 10 dígitos numéricos");
        }

        String cp = dom != null ? descifrar(dom.getCodigoPostal(), CODIGO_POSTAL_DEFECTO) : CODIGO_POSTAL_DEFECTO;
        if (!cp.isBlank() && !PATRON_CODIGO_POSTAL.matcher(cp).matches()) {
            throw new ValidacionNegocioException("El código postal '" + cp + "' no es válido. Debe contener exactamente 5 dígitos numéricos");
        }

        return new DatosRegistro(curp, rfc, correo, nombre, segundoNombre, apellidoPaterno, apellidoMaterno, telMovil, cp);
    }

    private static void validarIdentificadores(String curp, String rfc, String correo) {
        if (curp.isBlank() || curp.length() != 18) {
            throw new ValidacionNegocioException("La CURP es obligatoria y debe contener exactamente 18 caracteres (ej. HELC950815HDFRPR03)");
        }
        if (rfc.isBlank() || (rfc.length() != 12 && rfc.length() != 13)) {
            throw new ValidacionNegocioException("El RFC es obligatorio y debe contener 12 o 13 caracteres (ej. HELC950815ABC)");
        }
        if (!correo.isBlank()) {
            validarIdentificadorCorreo(correo);
        }
    }

    private static void validarIdentificadorCorreo(String correo) {
        if (!PATRON_CORREO.matcher(correo).matches()) {
            throw new ValidacionNegocioException("El correo electrónico '" + correo + "' no tiene un formato válido (ej. usuario@dominio.com)");
        }
    }

    /** Fecha de nacimiento no futura y mayoría de edad (18+ años). */
    private void validarFechaNacimiento(LocalDate fechaNac) {
        LocalDate hoy = LocalDate.now(zonaHoraria);
        if (fechaNac.isAfter(hoy)) {
            throw new ValidacionNegocioException("La fecha de nacimiento no puede ser una fecha futura");
        }
        if (Period.between(fechaNac, hoy).getYears() < EDAD_MINIMA) {
            throw new ValidacionNegocioException("El cliente debe ser mayor de edad (18 años o más). Fecha ingresada: " + fechaNac);
        }
    }

    private void validarDuplicados(String curp, String rfc, String correo) {
        if (usuarioRepository.existsByCurp(curp)) {
            throw new CurpDuplicadaException("Ya existe un cliente registrado con la CURP: " + curp);
        }
        if (usuarioRepository.existsByRfc(rfc)) {
            throw new RfcDuplicadoException("Ya existe un cliente registrado con el RFC: " + rfc);
        }
        if (!correo.isBlank() && usuarioRepository.existsByCorreo(correo)) {
            throw new CorreoDuplicadoException("Ya existe un cliente registrado con el correo: " + correo);
        }
    }

    /** Nombres y apellidos: mínimo indicado y máximo {@link PatronesValidacion#NOMBRE_MAX} caracteres. */
    private static void validarLongitud(String valor, int minimo, String campo) {
        int largo = valor.trim().length();
        if (largo < minimo) {
            throw new ValidacionNegocioException(campo + " debe tener al menos " + minimo + " caracteres");
        }
        if (largo > PatronesValidacion.NOMBRE_MAX) {
            throw new ValidacionNegocioException(campo + " no debe exceder " + PatronesValidacion.NOMBRE_MAX + " caracteres");
        }
    }

    /** Nombres y apellidos: solo letras y espacios. Un valor opcional vacío no se valida. */
    private static void validarSoloLetras(String valor, boolean obligatorio, String mensaje) {
        boolean vacio = valor == null || valor.isBlank();
        if (vacio ? obligatorio : !PATRON_SOLO_LETRAS.matcher(valor).matches()) {
            throw new ValidacionNegocioException(mensaje);
        }
    }

    private UsuarioEntity construirUsuario(DatosPersonalesDTO dp, LayawayClienteRequest request, DatosRegistro datos) {
        BigDecimal ceroDecimal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        InformacionFinancieraDTO info = request.getInformacionFinanciera();
        String ocupacion = info != null && info.getOcupacion() != null ? info.getOcupacion().trim() : "Cliente General";
        BigDecimal ingreso = info != null && info.getIngresoMensual() != null
                ? info.getIngresoMensual().setScale(2, RoundingMode.HALF_UP) : ceroDecimal;
        DatosContactoDTO dc = request.getDatosContacto();

        return UsuarioEntity.builder()
                .nombre(datos.nombre())
                .segundoNombre(datos.segundoNombre())
                .apellidoPaterno(datos.apellidoPaterno())
                .apellidoMaterno(datos.apellidoMaterno())
                .fechaNacimiento(fechaNacimiento(dp))
                .curp(datos.curp())
                .rfc(datos.rfc())
                .sexo(SexoEnum.normalizar(safeDecrypt(dp.getSexo())))
                .nacionalidad(descifrar(dp.getNacionalidad(), "Mexicana"))
                .estadoCivil(EstadoCivilEnum.normalizar(safeDecrypt(dp.getEstadoCivil())))
                .correo(datos.correo().isBlank() ? datos.curp().toLowerCase() + "@layaway.com" : datos.correo())
                .telefonoMovil(datos.telefonoMovil().isBlank() ? "0000000000" : datos.telefonoMovil())
                .telefonoAlternativo(dc != null ? descifrar(dc.getTelefonoAlt(), null) : null)
                .ocupacion(ocupacion)
                .empresa("Particular")
                .ingresoMensual(ingreso)
                .activo(true)
                .build();
    }

    private static void asignarDomicilio(UsuarioEntity usuario, DomicilioDTO dom, String cp) {
        if (dom == null) {
            return;
        }
        DomicilioEntity domicilioEntity = DomicilioEntity.builder()
                .calle(Objects.requireNonNullElse(dom.getCalle(), "No especificada"))
                .numeroExterior(Objects.requireNonNullElse(dom.getNumeroExterior(), "S/N"))
                .numeroInterior(dom.getNumeroInterior())
                .colonia(Objects.requireNonNullElse(dom.getColonia(), "Centro"))
                .municipio(Objects.requireNonNullElse(dom.getMunicipio(), "Principal"))
                .estado(Objects.requireNonNullElse(dom.getEstado(), "CDMX"))
                .codigoPostal(cp.isBlank() ? CODIGO_POSTAL_DEFECTO : cp)
                .pais(Objects.requireNonNullElse(dom.getPais(), "México"))
                .usuario(usuario)
                .build();
        usuario.setDomicilio(domicilioEntity);
    }

    /** Genera la cuenta bancaria de 16 dígitos con saldo en cero y devuelve su número. */
    private String asignarCuenta(UsuarioEntity usuario) {
        BigDecimal ceroDecimal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        String numeroCuenta = "4152" + String.format("%012d", Math.abs(secureRandom.nextLong() % 1_000_000_000_000L));
        CuentaEntity cuenta = CuentaEntity.builder()
                .usuario(usuario)
                .numeroCuenta(numeroCuenta)
                .saldoInicial(ceroDecimal)
                .saldoDisponible(ceroDecimal)
                .estatus("ACTIVA")
                .build();

        SaldoEntity saldo = SaldoEntity.builder()
                .usuario(usuario)
                .cuenta(cuenta)
                .saldoActual(ceroDecimal)
                .saldoRetenido(ceroDecimal)
                .saldoDisponible(ceroDecimal)
                .moneda("MXN")
                .build();

        cuenta.setSaldo(saldo);
        usuario.setCuenta(cuenta);
        return numeroCuenta;
    }

    /** Credenciales y biometría: el usuario es el correo (o la CURP) y la contraseña por defecto es la CURP. */
    private LoginEntity construirLogin(UsuarioEntity usuario, AutenticacionDTO auth, DatosPersonalesDTO dp, DatosRegistro datos) {
        String rawUsername = datos.correo().isBlank() ? datos.curp() : datos.correo();
        String userCifrado = cryptoService.encrypt(rawUsername);

        String plainPassword = datos.curp();
        if (auth != null && auth.getPassword() != null && !auth.getPassword().isBlank()) {
            plainPassword = safeDecrypt(auth.getPassword()).trim();
        }
        String passHash = cryptoService.hashPassword(plainPassword);

        Long rawBio = auth != null && auth.getFaceId() != null ? auth.getFaceId() : dp.getDatosBiometricos();
        BigDecimal bioPrecision = rawBio != null ? BigDecimal.valueOf(rawBio) : null;
        String bioCifrado = rawBio != null ? cryptoService.encrypt(String.valueOf(rawBio)) : null;

        return LoginEntity.builder()
                .usuario(usuario)
                .usernameCifrado(userCifrado)
                .usernameHash(cryptoService.hashBusqueda(rawUsername))
                .passwordHash(passHash)
                .datosBiometricosPrecision(bioPrecision)
                .datosBiometricosCifrados(bioCifrado)
                .sesionActiva(false)
                .tiempoInactividadSegundos(300)
                .build();
    }

    private static LocalDate fechaNacimiento(DatosPersonalesDTO dp) {
        return Objects.requireNonNullElse(dp.getFechaNacimiento(), FECHA_NACIMIENTO_DEFECTO);
    }

    // ─────────────────────────────
    // BANDERA 2: ACTUALIZACIÓN
    // ─────────────────────────────

    /**
     * Bandera 2: Actualización de datos protegiendo CURP/RFC.
     */
    private ClienteResponse actualizarCliente(LayawayClienteRequest request) {
        UsuarioEntity usuario = buscarUsuario(request, "El clienteId es obligatorio para la bandera 2 (Actualizar)");

        actualizarDatosPersonales(usuario, request.getDatosPersonales());
        actualizarContacto(usuario, request.getDatosContacto());
        actualizarDomicilio(usuario, request.getDomicilio());

        UsuarioEntity updated = usuarioRepository.save(usuario);
        log.info("Cliente actualizado con éxito ID: {}", updated.getId());

        return clienteMapper.entityToResponse(updated);
    }

    private void actualizarDatosPersonales(UsuarioEntity usuario, DatosPersonalesDTO dp) {
        if (dp == null) {
            return;
        }
        if (tieneTexto(dp.getNombre())) usuario.setNombre(dp.getNombre().trim());
        if (dp.getSegundoNombre() != null) usuario.setSegundoNombre(dp.getSegundoNombre().trim());
        if (tieneTexto(dp.getApellidoPaterno())) {
            validarLongitud(dp.getApellidoPaterno(), MINIMO_APELLIDO, "El apellido paterno");
            usuario.setApellidoPaterno(dp.getApellidoPaterno().trim());
        }
        if (tieneTexto(dp.getApellidoMaterno())) {
            validarLongitud(dp.getApellidoMaterno(), MINIMO_APELLIDO, "El apellido materno");
            usuario.setApellidoMaterno(dp.getApellidoMaterno().trim());
        }
        asignarSiNoEsNulo(dp.getFechaNacimiento(), usuario::setFechaNacimiento);
        if (dp.getSexo() != null) usuario.setSexo(SexoEnum.normalizar(safeDecrypt(dp.getSexo())));
        if (dp.getNacionalidad() != null) usuario.setNacionalidad(safeDecrypt(dp.getNacionalidad()).trim());
        if (dp.getEstadoCivil() != null) usuario.setEstadoCivil(EstadoCivilEnum.normalizar(safeDecrypt(dp.getEstadoCivil())));
        if (dp.getDatosBiometricos() != null && usuario.getLogin() != null) {
            usuario.getLogin().setDatosBiometricosPrecision(BigDecimal.valueOf(dp.getDatosBiometricos()));
            usuario.getLogin().setDatosBiometricosCifrados(cryptoService.encrypt(String.valueOf(dp.getDatosBiometricos())));
        }
    }

    private void actualizarContacto(UsuarioEntity usuario, DatosContactoDTO dc) {
        if (dc == null) {
            return;
        }
        if (tieneTexto(dc.getCorreo())) {
            String nuevoCorreo = dc.getCorreo().trim().toLowerCase();
            if (!nuevoCorreo.equalsIgnoreCase(usuario.getCorreo())) {
                if (usuarioRepository.existsByCorreo(nuevoCorreo)) {
                    throw new CorreoDuplicadoException("El correo " + nuevoCorreo + " ya pertenece a otro cliente");
                }
                validarIdentificadorCorreo(nuevoCorreo);
                validadorDominioCorreo.validar(nuevoCorreo);
                // Un correo nuevo debe confirmarse otra vez antes de volver a entregar token
                usuario.setCorreoVerificado(false);
            }
            usuario.setCorreo(nuevoCorreo);
        }
        if (tieneTexto(dc.getTelefonoMovil())) {
            usuario.setTelefonoMovil(dc.getTelefonoMovil().trim());
        }
        if (dc.getTelefonoAlt() != null) {
            usuario.setTelefonoAlternativo(dc.getTelefonoAlt().trim());
        }
    }

    private static void actualizarDomicilio(UsuarioEntity usuario, DomicilioDTO dom) {
        if (dom == null) {
            return;
        }
        DomicilioEntity domEntity = usuario.getDomicilio();
        if (domEntity == null) {
            domEntity = DomicilioEntity.builder().usuario(usuario).build();
            usuario.setDomicilio(domEntity);
        }
        asignarSiNoEsNulo(dom.getCalle(), domEntity::setCalle);
        asignarSiNoEsNulo(dom.getNumeroExterior(), domEntity::setNumeroExterior);
        asignarSiNoEsNulo(dom.getNumeroInterior(), domEntity::setNumeroInterior);
        asignarSiNoEsNulo(dom.getColonia(), domEntity::setColonia);
        asignarSiNoEsNulo(dom.getMunicipio(), domEntity::setMunicipio);
        asignarSiNoEsNulo(dom.getEstado(), domEntity::setEstado);
        asignarSiNoEsNulo(dom.getCodigoPostal(), domEntity::setCodigoPostal);
        asignarSiNoEsNulo(dom.getPais(), domEntity::setPais);
    }

    // ─────────────────────────────
    // BANDERA 3: BAJA LÓGICA
    // ─────────────────────────────

    /**
     * Bandera 3: Baja lógica y cancelación de cuenta.
     */
    private ClienteResponse eliminarCliente(LayawayClienteRequest request) {
        UsuarioEntity usuario = buscarUsuario(request, "El clienteId es obligatorio para la bandera 3 (Eliminar/Baja Lógica)");

        usuario.setActivo(false);
        if (usuario.getCuenta() != null) {
            usuario.getCuenta().setEstatus("CANCELADA");
        }
        if (usuario.getLogin() != null) {
            usuario.getLogin().setSesionActiva(false);
        }

        UsuarioEntity deactivated = usuarioRepository.save(usuario);
        log.info("Cliente dado de baja lógica ID: {}", deactivated.getId());

        return clienteMapper.entityToResponse(deactivated);
    }

    // ─────────────────────────────
    // UTILERÍAS
    // ─────────────────────────────

    private UsuarioEntity buscarUsuario(LayawayClienteRequest request, String mensajeSinId) {
        Long clienteId = request.getClienteId();
        if (clienteId == null || clienteId <= 0) {
            throw new ValidacionNegocioException(mensajeSinId);
        }
        return usuarioRepository.findById(clienteId)
                .orElseThrow(() -> new ClienteNoEncontradoException("Cliente con ID " + clienteId + " no encontrado"));
    }

    private static boolean tieneTexto(String valor) {
        return valor != null && !valor.isBlank();
    }

    private static <T> void asignarSiNoEsNulo(T valor, Consumer<T> setter) {
        if (valor != null) {
            setter.accept(valor);
        }
    }

    /** Valor descifrado y sin espacios en los extremos, o el valor por defecto si no viene. */
    private String descifrar(String valor, String porDefecto) {
        return valor != null ? safeDecrypt(valor).trim() : porDefecto;
    }

    /**
     * Descifra de forma segura cadenas que vengan en Base64/AES, o retorna el texto claro si no está cifrado.
     */
    private String safeDecrypt(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        try {
            return cryptoService.decrypt(text.trim());
        } catch (Exception e) {
            return text.trim();
        }
    }
}
