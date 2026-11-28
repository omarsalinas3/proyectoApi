package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.cliente.CuentaEntity;
import com.proyecto.servicios.entity.cliente.DomicilioEntity;
import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.SaldoEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.ClienteInactivoException;
import com.proyecto.servicios.exception.CorreoDuplicadoException;
import com.proyecto.servicios.exception.CuentaNoEncontradaException;
import com.proyecto.servicios.exception.UsuarioDuplicadoException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.handler.transaccion.ConfirmTxHandler;
import com.proyecto.servicios.handler.transaccion.SendTxHandler;
import com.proyecto.servicios.mapper.ClienteMapper;
import com.proyecto.servicios.model.cliente.dto.DomicilioDTO;
import com.proyecto.servicios.model.cliente.request.ClienteRegistroRequest;
import com.proyecto.servicios.model.cliente.request.ClienteUpdateRequest;
import com.proyecto.servicios.model.cliente.response.SaldoResponse;
import com.proyecto.servicios.model.transaccion.request.HistorialTransaccionesRequest;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.model.transaccion.response.TransaccionResponse;
import com.proyecto.servicios.repositorys.cliente.CuentaRepository;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.cliente.SaldoRepository;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.TransaccionRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.service.Impl.BiometricServiceImpl;
import com.proyecto.servicios.service.Impl.ClienteServiceImpl;
import com.proyecto.servicios.service.Impl.CuentaServiceImpl;
import com.proyecto.servicios.service.Impl.TransaccionServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Casos de servicios que no cubren sus pruebas principales: depósitos, biometría con datos incompletos, reglas de
 * registro/actualización/baja de clientes y la delegación del servicio de transacciones.
 */
@DisplayName("Pruebas Unitarias - Servicios (casos adicionales)")
class ServiciosCasosTest {

    @Nested
    @DisplayName("CuentaServiceImpl: depósitos y número de cuenta")
    class Cuentas {

        private final CuentaRepository cuentas = mock(CuentaRepository.class);
        private final SaldoRepository saldos = mock(SaldoRepository.class);
        private final ClienteMapper mapper = mock(ClienteMapper.class);
        private final CuentaServiceImpl servicio = new CuentaServiceImpl(cuentas, saldos, mapper);
        private CuentaEntity cuenta;
        private SaldoEntity saldo;

        @BeforeEach
        void setUp() {
            cuenta = CuentaEntity.builder().id(3L).numeroCuenta("1234567890123456").estatus("ACTIVA")
                    .saldoDisponible(new BigDecimal("100.00")).build();
            saldo = SaldoEntity.builder().id(3L).cuenta(cuenta).saldoActual(new BigDecimal("100.00"))
                    .saldoDisponible(new BigDecimal("90.00")).build();
            when(mapper.toSaldoResponse(any())).thenReturn(new SaldoResponse());
        }

        @Test
        @DisplayName("Depositar suma el monto redondeado a 2 decimales en la cuenta y en sus saldos")
        void depositar() {
            when(cuentas.findByNumeroCuentaParaActualizar("1234567890123456")).thenReturn(Optional.of(cuenta));
            when(saldos.findByCuentaId(3L)).thenReturn(Optional.of(saldo));

            SaldoResponse r = servicio.depositar(" 1234567890123456 ", new BigDecimal("50.005"));

            assertEquals(new BigDecimal("150.01"), cuenta.getSaldoDisponible());
            assertEquals(new BigDecimal("150.01"), saldo.getSaldoActual());
            assertEquals(new BigDecimal("140.01"), saldo.getSaldoDisponible());
            assertNotNull(r);
            verify(mapper).toSaldoResponse(saldo);
        }

        @Test
        @DisplayName("No se deposita a una cuenta inexistente, no activa o sin registro de saldos")
        void depositoRechazado() {
            BigDecimal monto = BigDecimal.TEN;
            when(cuentas.findByNumeroCuentaParaActualizar("0000")).thenReturn(Optional.empty());
            assertThrows(CuentaNoEncontradaException.class, () -> servicio.depositar("0000", monto));

            cuenta.setEstatus("CANCELADA");
            when(cuentas.findByNumeroCuentaParaActualizar("1234567890123456")).thenReturn(Optional.of(cuenta));
            ClienteInactivoException inactiva = assertThrows(ClienteInactivoException.class,
                    () -> servicio.depositar("1234567890123456", monto));
            assertTrue(inactiva.getMessage().contains("CANCELADA"));

            cuenta.setEstatus("ACTIVA");
            when(saldos.findByCuentaId(3L)).thenReturn(Optional.empty());
            assertThrows(CuentaNoEncontradaException.class, () -> servicio.depositar("1234567890123456", monto));
        }

        @Test
        @DisplayName("Si el número generado ya existe se genera otro")
        void numeroDeCuentaRepetido() {
            when(cuentas.existsByNumeroCuenta(anyString())).thenReturn(true, false);

            String numero = servicio.generarNumeroCuentaUnico();

            assertTrue(numero.matches("\\d{16}"));
            verify(cuentas, times(2)).existsByNumeroCuenta(anyString());
        }
    }

    @Nested
    @DisplayName("BiometricServiceImpl: datos incompletos")
    class Biometria {

        private final CryptoService crypto = mock(CryptoService.class);
        private final BiometricServiceImpl servicio = new BiometricServiceImpl(crypto);
        private final List<BigDecimal> vector = List.of(new BigDecimal("0.1"), new BigDecimal("0.2"));

        @Test
        @DisplayName("Cifrar: sin vector usa el dato escalar; sin ninguno devuelve null")
        void cifrar() {
            when(crypto.encryptBiometrics(new BigDecimal("0.98"))).thenReturn("esc");

            assertEquals("esc", servicio.cifrarVectorEmbedding(List.of(), new BigDecimal("0.98")));
            assertNull(servicio.cifrarVectorEmbedding(null, null));
        }

        @Test
        @DisplayName("Descifrar: nulo, vacío, texto descifrado vacío o error → lista vacía")
        void descifrar() {
            when(crypto.decrypt("vacio")).thenReturn(" ");
            when(crypto.decrypt("nulo")).thenReturn(null);
            when(crypto.decrypt("roto")).thenThrow(new IllegalStateException("no descifra"));
            when(crypto.decrypt("valores")).thenReturn("0.5, ,0.25,");

            assertTrue(servicio.descifrarVectorEmbedding(null).isEmpty());
            assertTrue(servicio.descifrarVectorEmbedding(" ").isEmpty());
            assertTrue(servicio.descifrarVectorEmbedding("vacio").isEmpty());
            assertTrue(servicio.descifrarVectorEmbedding("nulo").isEmpty());
            assertTrue(servicio.descifrarVectorEmbedding("roto").isEmpty());
            assertEquals(List.of(new BigDecimal("0.5"), new BigDecimal("0.25")), servicio.descifrarVectorEmbedding("valores"));
        }

        @Test
        @DisplayName("Similitud: vectores nulos, vacíos o de norma cero dan 0; tamaños distintos usan el menor")
        void similitud() {
            List<BigDecimal> ceros = List.of(BigDecimal.ZERO, BigDecimal.ZERO);
            assertEquals(0.0, servicio.calcularSimilitudCoseno(null, vector));
            assertEquals(0.0, servicio.calcularSimilitudCoseno(vector, null));
            assertEquals(0.0, servicio.calcularSimilitudCoseno(List.of(), vector));
            assertEquals(0.0, servicio.calcularSimilitudCoseno(vector, List.of()));
            assertEquals(0.0, servicio.calcularSimilitudCoseno(ceros, vector));
            assertEquals(0.0, servicio.calcularSimilitudCoseno(vector, ceros));
            assertEquals(1.0, servicio.calcularSimilitudCoseno(vector,
                    List.of(new BigDecimal("0.1"), new BigDecimal("0.2"), new BigDecimal("9"))), 1e-9);
        }

        @Test
        @DisplayName("Verificar: umbral por defecto, enrolamiento de un solo valor y comparación escalar directa")
        void verificar() {
            when(crypto.decrypt("vec")).thenReturn("0.1,0.2");
            when(crypto.decrypt("uno")).thenReturn("0.5");

            assertTrue(servicio.verificarBiometriaFacial(vector, null, "vec", null, null));
            assertTrue(servicio.verificarBiometriaFacial(vector, null, "vec", null, -1.0));
            // Un vector enrolado de un solo valor no sirve para la similitud: cae a la comparación escalar
            assertTrue(servicio.verificarBiometriaFacial(vector, new BigDecimal("0.50"), "uno", new BigDecimal("0.5"), 0.9));
            assertFalse(servicio.verificarBiometriaFacial(null, new BigDecimal("1"), null, new BigDecimal("2"), null));
        }

        @Test
        @DisplayName("Verificar sin datos suficientes: falso")
        void verificarSinDatos() {
            assertFalse(servicio.verificarBiometriaFacial(List.of(), null, null, null, null));
            assertFalse(servicio.verificarBiometriaFacial(vector, null, null, new BigDecimal("1"), null));
            assertFalse(servicio.verificarBiometriaFacial(null, null, "cifrado", null, null));
        }
    }

    @Nested
    @DisplayName("ClienteServiceImpl: reglas de registro, actualización y baja")
    class Clientes {

        private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
        private final LoginRepository logins = mock(LoginRepository.class);
        private final ClienteMapper mapper = mock(ClienteMapper.class);
        private final CryptoService crypto = mock(CryptoService.class);
        private final ClienteServiceImpl servicio = new ClienteServiceImpl(usuarios, logins, mock(CuentaService.class),
                crypto, mock(com.proyecto.servicios.service.BiometricService.class), mapper,
                mock(com.proyecto.servicios.correo.ValidadorDominioCorreo.class));

        @BeforeEach
        void setUp() {
            ReflectionTestUtils.setField(servicio, "zonaHoraria", ZoneId.of("America/Mexico_City"));
        }

        private static ClienteRegistroRequest.ClienteRegistroRequestBuilder registro() {
            return ClienteRegistroRequest.builder().curp("HELC950815HDFRPR03").rfc("HELC950815ABC")
                    .correo("carlos@example.com").username("carlos.h95").fechaNacimiento(LocalDate.of(1995, 8, 15))
                    .ingresoMensual(new BigDecimal("1000"));
        }

        @Test
        @DisplayName("Registro sin fecha de nacimiento o sin ingreso mensual se rechaza")
        void registroIncompleto() {
            ClienteRegistroRequest sinFecha = registro().fechaNacimiento(null).build();
            ClienteRegistroRequest sinIngreso = registro().ingresoMensual(null).build();

            assertThrows(ValidacionNegocioException.class, () -> servicio.registrarCliente(sinFecha));
            assertThrows(ValidacionNegocioException.class, () -> servicio.registrarCliente(sinIngreso));
            verifyNoInteractions(usuarios);
        }

        @Test
        @DisplayName("Registro con un nombre de usuario ya tomado se rechaza sin guardar")
        void usuarioDuplicado() {
            when(crypto.hashBusqueda("carlos.h95")).thenReturn("hash");
            when(logins.existsByUsernameHash("hash")).thenReturn(true);
            ClienteRegistroRequest request = registro().build();

            assertThrows(UsuarioDuplicadoException.class, () -> servicio.registrarCliente(request));
            verify(usuarios, never()).save(any());
        }

        @Test
        @DisplayName("Actualizar con el correo de otro cliente se rechaza; con el propio (otra capitalización) no se revisa")
        void actualizarCorreo() {
            UsuarioEntity usuario = UsuarioEntity.builder().id(1L).correo("ana@example.com").build();
            when(usuarios.findById(1L)).thenReturn(Optional.of(usuario));
            when(usuarios.existsByCorreoAndIdNot("otro@example.com", 1L)).thenReturn(true);
            when(usuarios.save(usuario)).thenReturn(usuario);
            ClienteUpdateRequest ajeno = new ClienteUpdateRequest();
            ajeno.setId(1L);
            ajeno.setCorreo(" Otro@Example.com ");

            assertThrows(CorreoDuplicadoException.class, () -> servicio.actualizarCliente(ajeno));

            ClienteUpdateRequest propio = new ClienteUpdateRequest();
            propio.setId(1L);
            propio.setCorreo("ANA@example.com");
            servicio.actualizarCliente(propio);
            assertEquals("ana@example.com", usuario.getCorreo());
            verify(usuarios, never()).existsByCorreoAndIdNot(eq("ana@example.com"), any());
        }

        @Test
        @DisplayName("Actualizar el domicilio solo cuando la petición lo trae y el cliente ya tiene uno")
        void actualizarDomicilio() {
            DomicilioEntity domicilio = new DomicilioEntity();
            UsuarioEntity conDomicilio = UsuarioEntity.builder().id(1L).domicilio(domicilio).build();
            UsuarioEntity sinDomicilio = UsuarioEntity.builder().id(2L).build();
            when(usuarios.findById(1L)).thenReturn(Optional.of(conDomicilio));
            when(usuarios.findById(2L)).thenReturn(Optional.of(sinDomicilio));
            DomicilioDTO dto = DomicilioDTO.builder().calle("Reforma").build();
            ClienteUpdateRequest r1 = new ClienteUpdateRequest();
            r1.setId(1L);
            r1.setDomicilio(dto);
            ClienteUpdateRequest r2 = new ClienteUpdateRequest();
            r2.setId(2L);
            r2.setDomicilio(dto);

            servicio.actualizarCliente(r1);
            servicio.actualizarCliente(r2);

            verify(mapper, times(1)).updateDomicilioFromDto(dto, domicilio);
        }

        @Test
        @DisplayName("Baja lógica de un cliente sin cuenta ni login solo lo marca inactivo")
        void bajaSinCuentaNiLogin() {
            UsuarioEntity usuario = UsuarioEntity.builder().id(1L).activo(true).build();
            when(usuarios.findById(1L)).thenReturn(Optional.of(usuario));
            when(usuarios.save(usuario)).thenReturn(usuario);

            servicio.eliminarClienteLogico(1L);

            assertFalse(usuario.getActivo());
        }

        @Test
        @DisplayName("Baja lógica cierra la sesión activa del cliente")
        void bajaCierraSesion() {
            LoginEntity login = new LoginEntity();
            login.setSesionActiva(true);
            UsuarioEntity usuario = UsuarioEntity.builder().id(1L).activo(true).login(login).build();
            when(usuarios.findById(1L)).thenReturn(Optional.of(usuario));
            when(usuarios.save(usuario)).thenReturn(usuario);

            servicio.eliminarClienteLogico(1L);

            assertFalse(login.getSesionActiva());
        }
    }

    @Nested
    @DisplayName("TransaccionServiceImpl")
    class Transacciones {

        private final SendTxHandler sendTx = mock(SendTxHandler.class);
        private final ConfirmTxHandler confirmTx = mock(ConfirmTxHandler.class);
        private final TransaccionRepository repositorio = mock(TransaccionRepository.class);
        private final TransaccionServiceImpl servicio = new TransaccionServiceImpl(sendTx, confirmTx, repositorio,
                mock(ProductoCatalogoRepository.class), new EnriquecedorCatalogo("https://img.test"),
                mock(com.proyecto.servicios.service.CodigoVerificacionService.class));
        private final UsuarioAutenticado ana = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);

        @Test
        @DisplayName("Enviar y confirmar delegan en la cadena de handlers")
        void delegacion() {
            TransaccionRequest request = TransaccionRequest.builder().build();
            TransaccionResponse enviada = TransaccionResponse.builder().upc("TX1").build();
            TransaccionResponse confirmada = TransaccionResponse.builder().upc("TX1").build();
            when(sendTx.ejecutar(request, ana)).thenReturn(enviada);
            when(confirmTx.ejecutar("TX1", ana)).thenReturn(confirmada);

            assertSame(enviada, servicio.enviar(request, ana));
            assertSame(confirmada, servicio.confirmar("TX1", ana));
        }

        @Test
        @DisplayName("Historial sin página ni tamaño usa la primera página de 10")
        void historialPaginaPorDefecto() {
            when(repositorio.findByUsuarioIdOrderByFechaCreacionDesc(eq(5L), any())).thenReturn(Page.empty());
            HistorialTransaccionesRequest request = new HistorialTransaccionesRequest();
            request.setPagina(null);
            request.setTamanio(null);

            servicio.historial(request, ana);

            verify(repositorio).findByUsuarioIdOrderByFechaCreacionDesc(5L, PageRequest.of(0, 10));
        }

        @Test
        @DisplayName("Un token de cliente sin id no consulta historial")
        void historialSinCliente() {
            UsuarioAutenticado sinId = new UsuarioAutenticado(null, "ana", RolEnum.CLIENTE);
            HistorialTransaccionesRequest request = new HistorialTransaccionesRequest();

            assertThrows(AccesoDenegadoException.class, () -> servicio.historial(request, sinId));
        }
    }
}
