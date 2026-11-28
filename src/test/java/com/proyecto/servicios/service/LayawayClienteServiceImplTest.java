package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.CuentaEntity;
import com.proyecto.servicios.entity.cliente.DomicilioEntity;
import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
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
import com.proyecto.servicios.service.Impl.LayawayClienteServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Pruebas Unitarias - LayawayClienteServiceImpl")
class LayawayClienteServiceImplTest {

    private static final String CURP = "HELC950815HDFRPR03";
    private static final String RFC = "HELC950815ABC";

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private CryptoService cryptoService;
    @Mock
    private ClienteMapper clienteMapper;

    @Mock
    private com.proyecto.servicios.correo.ValidadorDominioCorreo validadorDominioCorreo;

    @InjectMocks
    private LayawayClienteServiceImpl servicio;

    private final ClienteResponse respuesta = ClienteResponse.builder().id(7L).build();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(servicio, "zonaHoraria", ZoneId.of("America/Mexico_City"));
        // Los valores con prefijo "enc:" simulan datos cifrados; el resto no se puede descifrar y se usa tal cual
        when(cryptoService.decrypt(anyString())).thenAnswer(i -> {
            String valor = i.getArgument(0);
            if (valor.startsWith("enc:")) {
                return valor.substring(4);
            }
            throw new IllegalArgumentException("no cifrado");
        });
        when(cryptoService.encrypt(anyString())).thenAnswer(i -> "v2:" + i.getArgument(0));
        when(cryptoService.hashPassword(anyString())).thenAnswer(i -> "hash:" + i.getArgument(0));
        when(cryptoService.hashBusqueda(anyString())).thenAnswer(i -> "hb:" + i.getArgument(0));
        when(usuarioRepository.save(any(UsuarioEntity.class))).thenAnswer(i -> i.getArgument(0));
        when(clienteMapper.entityToResponse(any(UsuarioEntity.class))).thenReturn(respuesta);
    }

    // ─────────────────────────────
    // BANDERA
    // ─────────────────────────────

    @Test
    @DisplayName("Sin petición o sin bandera, y con bandera desconocida, se rechaza")
    void banderaInvalida() {
        LayawayClienteRequest sinBandera = LayawayClienteRequest.builder().build();
        LayawayClienteRequest banderaDesconocida = LayawayClienteRequest.builder().bandera(9).build();

        assertThrows(ValidacionNegocioException.class, () -> servicio.procesarOperacionCliente(null));
        assertThrows(ValidacionNegocioException.class, () -> servicio.procesarOperacionCliente(sinBandera));
        ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class,
                () -> servicio.procesarOperacionCliente(banderaDesconocida));
        assertTrue(ex.getMessage().contains("Bandera no soportada: 9"));
    }

    // ─────────────────────────────
    // BANDERA 1: ALTA
    // ─────────────────────────────

    @Test
    @DisplayName("Alta completa con datos cifrados: descifra, normaliza y arma cuenta, saldo, domicilio y login")
    void altaCompletaCifrada() {
        LayawayClienteRequest request = LayawayClienteRequest.builder()
                .bandera(1)
                .datosPersonales(DatosPersonalesDTO.builder()
                        .nombre("enc: Carlos ").segundoNombre("enc:Eduardo").apellidoPaterno("enc:Hernández")
                        .apellidoMaterno("enc:López").fechaNacimiento(LocalDate.of(1995, 8, 15))
                        .curp("enc:" + CURP.toLowerCase()).rfc("enc:" + RFC.toLowerCase()).sexo("enc:Masculino")
                        .nacionalidad("enc:Mexicana").estadoCivil("enc:SOLTERO").datosBiometricos(123L).build())
                .datosContacto(DatosContactoDTO.builder()
                        .correo("enc:Carlos@Correo.com").telefonoMovil("enc:5512345678").telefonoAlt("enc:5587654321").build())
                .domicilio(DomicilioDTO.builder().calle("Reforma").numeroExterior("10").numeroInterior("2")
                        .colonia("Juárez").municipio("Cuauhtémoc").estado("CDMX").codigoPostal("enc:06600").pais("México").build())
                .informacionFinanciera(InformacionFinancieraDTO.builder().ocupacion(" Ingeniero ")
                        .ingresoMensual(new BigDecimal("25000.555")).build())
                .autenticacion(AutenticacionDTO.builder().password("enc:Clave#2026").faceId(987L).build())
                .build();

        assertSame(respuesta, servicio.procesarOperacionCliente(request));

        UsuarioEntity usuario = guardado();
        assertEquals("Carlos", usuario.getNombre());
        assertEquals("Eduardo", usuario.getSegundoNombre());
        assertEquals(CURP, usuario.getCurp());
        assertEquals(RFC, usuario.getRfc());
        assertEquals("carlos@correo.com", usuario.getCorreo());
        assertEquals("5512345678", usuario.getTelefonoMovil());
        assertEquals("5587654321", usuario.getTelefonoAlternativo());
        assertEquals("M", usuario.getSexo());
        assertEquals("Mexicana", usuario.getNacionalidad());
        assertEquals("Ingeniero", usuario.getOcupacion());
        assertEquals(new BigDecimal("25000.56"), usuario.getIngresoMensual());
        assertTrue(usuario.getActivo());

        DomicilioEntity domicilio = usuario.getDomicilio();
        assertEquals("06600", domicilio.getCodigoPostal());
        assertEquals("Reforma", domicilio.getCalle());
        assertEquals("2", domicilio.getNumeroInterior());

        CuentaEntity cuenta = usuario.getCuenta();
        assertEquals(16, cuenta.getNumeroCuenta().length());
        assertTrue(cuenta.getNumeroCuenta().startsWith("4152"));
        assertEquals("ACTIVA", cuenta.getEstatus());
        assertEquals("MXN", cuenta.getSaldo().getMoneda());

        LoginEntity login = usuario.getLogin();
        assertEquals("v2:carlos@correo.com", login.getUsernameCifrado());
        assertEquals("hb:carlos@correo.com", login.getUsernameHash());
        assertEquals("hash:Clave#2026", login.getPasswordHash());
        assertEquals(BigDecimal.valueOf(987L), login.getDatosBiometricosPrecision());
        assertEquals("v2:987", login.getDatosBiometricosCifrados());
        assertFalse(login.getSesionActiva());
    }

    @Test
    @DisplayName("Alta mínima en claro: aplica los valores por defecto (correo, teléfono, fecha, contraseña = CURP)")
    void altaMinimaConValoresPorDefecto() {
        LayawayClienteRequest request = LayawayClienteRequest.builder()
                .bandera(1)
                .datosPersonales(personales().datosBiometricos(55L).build())
                .autenticacion(AutenticacionDTO.builder().password("  ").build())
                .build();

        servicio.procesarOperacionCliente(request);

        UsuarioEntity usuario = guardado();
        assertEquals(CURP.toLowerCase() + "@layaway.com", usuario.getCorreo());
        assertEquals("0000000000", usuario.getTelefonoMovil());
        assertNull(usuario.getTelefonoAlternativo());
        assertNull(usuario.getSegundoNombre());
        assertEquals(LocalDate.of(1990, 1, 1), usuario.getFechaNacimiento());
        assertEquals("Mexicana", usuario.getNacionalidad());
        assertEquals("Cliente General", usuario.getOcupacion());
        assertEquals(new BigDecimal("0.00"), usuario.getIngresoMensual());
        assertNull(usuario.getDomicilio());
        assertEquals("v2:" + CURP, usuario.getLogin().getUsernameCifrado());
        assertEquals("hash:" + CURP, usuario.getLogin().getPasswordHash());
        assertEquals(BigDecimal.valueOf(55L), usuario.getLogin().getDatosBiometricosPrecision());
        verify(usuarioRepository, never()).existsByCorreo(anyString());
    }

    @Test
    @DisplayName("Sin biometría y con secciones vacías: no guarda Face ID y el domicilio toma los valores por defecto")
    void altaSinBiometriaConDomicilioVacio() {
        LayawayClienteRequest request = LayawayClienteRequest.builder()
                .bandera(1)
                .datosPersonales(personales().build())
                .datosContacto(DatosContactoDTO.builder().build())
                .domicilio(DomicilioDTO.builder().codigoPostal(" ").pais(null).build())
                .informacionFinanciera(InformacionFinancieraDTO.builder().build())
                .autenticacion(AutenticacionDTO.builder().build())
                .build();

        servicio.procesarOperacionCliente(request);

        UsuarioEntity usuario = guardado();
        assertNull(usuario.getLogin().getDatosBiometricosPrecision());
        assertNull(usuario.getLogin().getDatosBiometricosCifrados());
        assertEquals("hash:" + CURP, usuario.getLogin().getPasswordHash());
        DomicilioEntity domicilio = usuario.getDomicilio();
        assertEquals("00000", domicilio.getCodigoPostal());
        assertEquals("No especificada", domicilio.getCalle());
        assertEquals("S/N", domicilio.getNumeroExterior());
        assertEquals("Centro", domicilio.getColonia());
        assertEquals("Principal", domicilio.getMunicipio());
        assertEquals("CDMX", domicilio.getEstado());
        assertEquals("México", domicilio.getPais());
        assertEquals("Cliente General", usuario.getOcupacion());
    }

    @Test
    @DisplayName("Alta sin datos personales se rechaza")
    void altaSinDatosPersonales() {
        LayawayClienteRequest request = LayawayClienteRequest.builder().bandera(1).build();

        assertThrows(ValidacionNegocioException.class, () -> servicio.procesarOperacionCliente(request));
    }

    @Test
    @DisplayName("CURP y RFC: obligatorios y con longitud oficial")
    void curpYRfcInvalidos() {
        assertRechazo(personales().curp(null), null, null, "CURP");
        assertRechazo(personales().curp("ABC"), null, null, "CURP");
        assertRechazo(personales().rfc(null), null, null, "RFC");
        assertRechazo(personales().rfc("ABC123"), null, null, "RFC");
    }

    @Test
    @DisplayName("Correo con formato inválido se rechaza")
    void correoInvalido() {
        assertRechazo(personales(), DatosContactoDTO.builder().correo("no-es-correo"), null, "correo");
    }

    @Test
    @DisplayName("Fecha de nacimiento futura o menor de edad se rechazan")
    void fechaDeNacimiento() {
        LocalDate hoy = LocalDate.now(ZoneId.of("America/Mexico_City"));
        assertRechazo(personales().fechaNacimiento(hoy.plusDays(5)), null, null, "futura");
        assertRechazo(personales().fechaNacimiento(hoy.minusYears(10)), null, null, "mayor de edad");
    }

    @Test
    @DisplayName("CURP, RFC o correo ya registrados")
    void duplicados() {
        when(usuarioRepository.existsByCurp(CURP)).thenReturn(true);
        LayawayClienteRequest curpDuplicada = alta(personales(), null, null);
        assertThrows(CurpDuplicadaException.class, () -> servicio.procesarOperacionCliente(curpDuplicada));

        when(usuarioRepository.existsByCurp(CURP)).thenReturn(false);
        when(usuarioRepository.existsByRfc(RFC)).thenReturn(true);
        LayawayClienteRequest rfcDuplicado = alta(personales(), null, null);
        assertThrows(RfcDuplicadoException.class, () -> servicio.procesarOperacionCliente(rfcDuplicado));

        when(usuarioRepository.existsByRfc(RFC)).thenReturn(false);
        when(usuarioRepository.existsByCorreo("ana@correo.com")).thenReturn(true);
        LayawayClienteRequest correoDuplicado = alta(personales(), DatosContactoDTO.builder().correo("ana@correo.com"), null);
        assertThrows(CorreoDuplicadoException.class, () -> servicio.procesarOperacionCliente(correoDuplicado));
    }

    @Test
    @DisplayName("Nombres y apellidos: obligatorios y solo letras; el segundo nombre es opcional")
    void nombresInvalidos() {
        assertRechazo(personales().nombre(null), null, null, "El nombre");
        assertRechazo(personales().nombre("Carl0s"), null, null, "El nombre");
        assertRechazo(personales().segundoNombre("Ed#"), null, null, "segundo nombre");
        assertRechazo(personales().apellidoPaterno("  "), null, null, "apellido paterno");
        assertRechazo(personales().apellidoPaterno("H3rnández"), null, null, "apellido paterno");
        assertRechazo(personales().apellidoMaterno(null), null, null, "apellido materno");
        assertRechazo(personales().apellidoMaterno("L0pez"), null, null, "apellido materno");
        assertRechazo(personales().nombre("C"), null, null, "al menos 2");
        assertRechazo(personales().apellidoPaterno("Li"), null, null, "al menos 3");
        assertRechazo(personales().apellidoMaterno("Wu"), null, null, "al menos 3");
        assertRechazo(personales().nombre("a".repeat(37)), null, null, "no debe exceder 36");
        assertRechazo(personales().apellidoPaterno("a".repeat(37)), null, null, "no debe exceder 36");
    }

    @Test
    @DisplayName("El segundo nombre en blanco no se valida")
    void segundoNombreEnBlanco() {
        servicio.procesarOperacionCliente(alta(personales().segundoNombre("  "), null, null));

        assertEquals("", guardado().getSegundoNombre());
    }

    @Test
    @DisplayName("Teléfono móvil y código postal con formato inválido")
    void telefonoYCodigoPostalInvalidos() {
        assertRechazo(personales(), DatosContactoDTO.builder().telefonoMovil("55-1234"), null, "teléfono");
        assertRechazo(personales(), null, DomicilioDTO.builder().codigoPostal("6600"), "código postal");
    }

    // ─────────────────────────────
    // BANDERA 2: ACTUALIZACIÓN
    // ─────────────────────────────

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L})
    @DisplayName("Actualizar y eliminar exigen un clienteId positivo")
    void clienteIdInvalido(long id) {
        LayawayClienteRequest actualizar = LayawayClienteRequest.builder().bandera(2).clienteId(id).build();
        LayawayClienteRequest eliminar = LayawayClienteRequest.builder().bandera(3).clienteId(id).build();
        LayawayClienteRequest sinId = LayawayClienteRequest.builder().bandera(2).build();

        assertThrows(ValidacionNegocioException.class, () -> servicio.procesarOperacionCliente(actualizar));
        assertThrows(ValidacionNegocioException.class, () -> servicio.procesarOperacionCliente(eliminar));
        assertThrows(ValidacionNegocioException.class, () -> servicio.procesarOperacionCliente(sinId));
    }

    @Test
    @DisplayName("Actualizar o eliminar un cliente inexistente")
    void clienteInexistente() {
        when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());
        LayawayClienteRequest actualizar = LayawayClienteRequest.builder().bandera(2).clienteId(99L).build();
        LayawayClienteRequest eliminar = LayawayClienteRequest.builder().bandera(3).clienteId(99L).build();

        assertThrows(ClienteNoEncontradoException.class, () -> servicio.procesarOperacionCliente(actualizar));
        assertThrows(ClienteNoEncontradoException.class, () -> servicio.procesarOperacionCliente(eliminar));
    }

    @Test
    @DisplayName("Actualización completa: datos personales, biometría, contacto y domicilio nuevo")
    void actualizacionCompleta() {
        UsuarioEntity usuario = existente();
        usuario.setLogin(LoginEntity.builder().build());
        when(usuarioRepository.existsByCorreo("nuevo@correo.com")).thenReturn(false);

        LayawayClienteRequest request = LayawayClienteRequest.builder()
                .bandera(2).clienteId(5L)
                .datosPersonales(DatosPersonalesDTO.builder().nombre(" Ana ").segundoNombre(" María ")
                        .apellidoPaterno(" Ruiz ").apellidoMaterno(" Soto ").fechaNacimiento(LocalDate.of(1990, 2, 3))
                        .sexo("enc:F").nacionalidad("enc: Española ").estadoCivil("enc:CASADA").datosBiometricos(77L).build())
                .datosContacto(DatosContactoDTO.builder().correo(" Nuevo@Correo.com ").telefonoMovil(" 5511112222 ")
                        .telefonoAlt(" 5533334444 ").build())
                .domicilio(DomicilioDTO.builder().calle("Insurgentes").numeroExterior("100").numeroInterior("B")
                        .colonia("Roma").municipio("Cuauhtémoc").estado("CDMX").codigoPostal("06700").pais("México").build())
                .build();

        assertSame(respuesta, servicio.procesarOperacionCliente(request));

        assertEquals("Ana", usuario.getNombre());
        assertEquals("María", usuario.getSegundoNombre());
        assertEquals("Ruiz", usuario.getApellidoPaterno());
        assertEquals("Soto", usuario.getApellidoMaterno());
        assertEquals(LocalDate.of(1990, 2, 3), usuario.getFechaNacimiento());
        assertEquals("F", usuario.getSexo());
        assertEquals("Española", usuario.getNacionalidad());
        assertNotNull(usuario.getEstadoCivil());
        assertEquals(BigDecimal.valueOf(77L), usuario.getLogin().getDatosBiometricosPrecision());
        assertEquals("v2:77", usuario.getLogin().getDatosBiometricosCifrados());
        assertEquals("nuevo@correo.com", usuario.getCorreo());
        assertEquals("5511112222", usuario.getTelefonoMovil());
        assertEquals("5533334444", usuario.getTelefonoAlternativo());
        DomicilioEntity domicilio = usuario.getDomicilio();
        assertSame(usuario, domicilio.getUsuario());
        assertEquals("Insurgentes", domicilio.getCalle());
        assertEquals("100", domicilio.getNumeroExterior());
        assertEquals("B", domicilio.getNumeroInterior());
        assertEquals("Roma", domicilio.getColonia());
        assertEquals("Cuauhtémoc", domicilio.getMunicipio());
        assertEquals("CDMX", domicilio.getEstado());
        assertEquals("06700", domicilio.getCodigoPostal());
        assertEquals("México", domicilio.getPais());
    }

    @Test
    @DisplayName("Actualización parcial: los campos vacíos o nulos no cambian y el domicilio existente se conserva")
    void actualizacionParcial() {
        UsuarioEntity usuario = existente();
        DomicilioEntity domicilio = DomicilioEntity.builder().calle("Original").codigoPostal("01000").build();
        usuario.setDomicilio(domicilio);

        LayawayClienteRequest request = LayawayClienteRequest.builder()
                .bandera(2).clienteId(5L)
                .datosPersonales(DatosPersonalesDTO.builder().nombre(" ").apellidoPaterno("").apellidoMaterno(" ")
                        .datosBiometricos(10L).build())
                .datosContacto(DatosContactoDTO.builder().correo(" ").telefonoMovil("").build())
                .domicilio(DomicilioDTO.builder().pais(null).build())
                .build();

        servicio.procesarOperacionCliente(request);

        assertEquals("Carlos", usuario.getNombre());
        assertEquals("Hernández", usuario.getApellidoPaterno());
        assertEquals("López", usuario.getApellidoMaterno());
        assertEquals("carlos@correo.com", usuario.getCorreo());
        assertEquals("5512345678", usuario.getTelefonoMovil());
        assertSame(domicilio, usuario.getDomicilio());
        assertEquals("Original", domicilio.getCalle());
        assertEquals("01000", domicilio.getCodigoPostal());
        verify(cryptoService, never()).encrypt(anyString());
    }

    @Test
    @DisplayName("Actualizar a un correo de otro cliente se rechaza; el mismo correo no se revisa")
    void actualizacionCorreo() {
        existente();
        when(usuarioRepository.existsByCorreo("otro@correo.com")).thenReturn(true);
        LayawayClienteRequest correoAjeno = LayawayClienteRequest.builder().bandera(2).clienteId(5L)
                .datosContacto(DatosContactoDTO.builder().correo("otro@correo.com").build()).build();
        LayawayClienteRequest mismoCorreo = LayawayClienteRequest.builder().bandera(2).clienteId(5L)
                .datosContacto(DatosContactoDTO.builder().correo("CARLOS@correo.com").build()).build();

        assertThrows(CorreoDuplicadoException.class, () -> servicio.procesarOperacionCliente(correoAjeno));
        servicio.procesarOperacionCliente(mismoCorreo);
        verify(usuarioRepository, never()).existsByCorreo("carlos@correo.com");
    }

    // ─────────────────────────────
    // BANDERA 3: BAJA LÓGICA
    // ─────────────────────────────

    @Test
    @DisplayName("Baja lógica: desactiva al cliente, cancela la cuenta y cierra la sesión")
    void bajaLogica() {
        UsuarioEntity usuario = existente();
        usuario.setCuenta(CuentaEntity.builder().estatus("ACTIVA").build());
        usuario.setLogin(LoginEntity.builder().sesionActiva(true).build());

        assertSame(respuesta, servicio.procesarOperacionCliente(
                LayawayClienteRequest.builder().bandera(3).clienteId(5L).build()));

        assertFalse(usuario.getActivo());
        assertEquals("CANCELADA", usuario.getCuenta().getEstatus());
        assertFalse(usuario.getLogin().getSesionActiva());
    }

    @Test
    @DisplayName("Baja lógica de un cliente sin cuenta ni login")
    void bajaLogicaSinCuentaNiLogin() {
        UsuarioEntity usuario = existente();

        servicio.procesarOperacionCliente(LayawayClienteRequest.builder().bandera(3).clienteId(5L).build());

        assertFalse(usuario.getActivo());
        assertNull(usuario.getCuenta());
    }

    // ─────────────────────────────
    // AUXILIARES
    // ─────────────────────────────

    private static DatosPersonalesDTO.DatosPersonalesDTOBuilder personales() {
        return DatosPersonalesDTO.builder().nombre("Carlos").apellidoPaterno("Hernández").apellidoMaterno("López")
                .curp(CURP).rfc(RFC);
    }

    private static LayawayClienteRequest alta(DatosPersonalesDTO.DatosPersonalesDTOBuilder dp,
                                              DatosContactoDTO.DatosContactoDTOBuilder dc,
                                              DomicilioDTO.DomicilioDTOBuilder dom) {
        return LayawayClienteRequest.builder()
                .bandera(1)
                .datosPersonales(dp.build())
                .datosContacto(dc != null ? dc.build() : null)
                .domicilio(dom != null ? dom.build() : null)
                .build();
    }

    private void assertRechazo(DatosPersonalesDTO.DatosPersonalesDTOBuilder dp, DatosContactoDTO.DatosContactoDTOBuilder dc,
                               DomicilioDTO.DomicilioDTOBuilder dom, String fragmento) {
        LayawayClienteRequest request = alta(dp, dc, dom);
        ValidacionNegocioException ex = assertThrows(ValidacionNegocioException.class,
                () -> servicio.procesarOperacionCliente(request));
        assertTrue(ex.getMessage().contains(fragmento), () -> "Mensaje inesperado: " + ex.getMessage());
    }

    private UsuarioEntity guardado() {
        ArgumentCaptor<UsuarioEntity> captor = ArgumentCaptor.forClass(UsuarioEntity.class);
        verify(usuarioRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Actualizar biometría de un cliente sin login no falla; sin sección de contacto no cambia el contacto")
    void actualizacionBiometriaSinLogin() {
        UsuarioEntity usuario = existente();
        LayawayClienteRequest request = LayawayClienteRequest.builder().bandera(2).clienteId(5L)
                .datosPersonales(DatosPersonalesDTO.builder().datosBiometricos(77L).build()).build();

        assertSame(respuesta, servicio.procesarOperacionCliente(request));

        assertNull(usuario.getLogin());
        assertEquals("carlos@correo.com", usuario.getCorreo());
        assertEquals("5512345678", usuario.getTelefonoMovil());
    }

    @Test
    @DisplayName("Un RFC en blanco se rechaza como obligatorio")
    void rfcEnBlanco() {
        assertRechazo(personales().rfc("   "), null, null, "RFC");
    }

    private UsuarioEntity existente() {
        UsuarioEntity usuario = UsuarioEntity.builder().id(5L).nombre("Carlos").apellidoPaterno("Hernández")
                .apellidoMaterno("López").correo("carlos@correo.com").telefonoMovil("5512345678").activo(true).build();
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario));
        return usuario;
    }
}
