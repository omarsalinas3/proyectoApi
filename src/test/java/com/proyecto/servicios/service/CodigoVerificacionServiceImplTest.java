package com.proyecto.servicios.service;

import com.proyecto.servicios.correo.CorreoNoEnviadoException;
import com.proyecto.servicios.correo.EnvioCorreo;
import com.proyecto.servicios.correo.MensajeCorreo;
import com.proyecto.servicios.entity.cliente.DesafioLoginEntity;
import com.proyecto.servicios.entity.cliente.LoginEntity;
import com.proyecto.servicios.entity.cliente.UsuarioEntity;
import com.proyecto.servicios.exception.CredencialesInvalidasException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.repositorys.cliente.DesafioLoginRepository;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.service.Impl.CodigoVerificacionServiceImpl;
import com.proyecto.servicios.util.CryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Códigos por correo: confirmación del correo al registrarse y autorización de pagos (ligada a producto y monto).
 * El repositorio es un mapa en memoria y el reloj se puede adelantar para probar vigencia y esperas de reenvío.
 */
@DisplayName("Pruebas Unitarias - CodigoVerificacionServiceImpl")
class CodigoVerificacionServiceImplTest {

    private static final Pattern SEIS_DIGITOS = Pattern.compile("\\b(\\d{6})\\b");

    /** Reloj que se puede adelantar. */
    static final class RelojMovil extends Clock {
        private Instant ahora = Instant.parse("2026-11-27T18:00:00Z");

        void avanzar(Duration d) {
            ahora = ahora.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    }

    private final Map<String, DesafioLoginEntity> desafios = new HashMap<>();
    private final DesafioLoginRepository desafioRepository = mock(DesafioLoginRepository.class);
    private final LoginRepository loginRepository = mock(LoginRepository.class);
    private final CryptoService crypto = mock(CryptoService.class);
    private final EnvioCorreo envioCorreo = mock(EnvioCorreo.class);
    private final RelojMovil reloj = new RelojMovil();
    private final CodigoVerificacionServiceImpl servicio = new CodigoVerificacionServiceImpl(desafioRepository,
            loginRepository, crypto, envioCorreo, reloj, 5, 5, 60, 3);

    private UsuarioEntity usuario;
    private LoginEntity login;

    @BeforeEach
    void setUp() {
        usuario = UsuarioEntity.builder().id(5L).nombre("Ana").correo("ana.lopez@gmail.com").activo(true).build();
        login = LoginEntity.builder().usuario(usuario).build();
        when(crypto.hashBusqueda(anyString())).thenAnswer(i -> "h:" + i.getArgument(0));
        when(loginRepository.findConUsuarioByUsuarioId(5L)).thenReturn(Optional.of(login));
        when(desafioRepository.save(any(DesafioLoginEntity.class))).thenAnswer(i -> {
            DesafioLoginEntity d = i.getArgument(0);
            desafios.put(d.getId(), d);
            return d;
        });
        when(desafioRepository.findById(anyString())).thenAnswer(i -> Optional.ofNullable(desafios.get(i.<String>getArgument(0))));
        when(desafioRepository.findFirstByUsuarioIdAndPropositoAndUsadoFalseOrderByFechaCreacionDesc(anyLong(), anyString()))
                .thenAnswer(i -> desafios.values().stream()
                        .filter(d -> d.getUsuarioId().equals(i.getArgument(0)) && d.getProposito().equals(i.getArgument(1))
                                && !d.isUsado())
                        .max(Comparator.comparing(DesafioLoginEntity::getFechaCreacion)));
    }

    /** Código que llegó en el último correo enviado. */
    private String ultimoCodigo() {
        ArgumentCaptor<MensajeCorreo> correo = ArgumentCaptor.forClass(MensajeCorreo.class);
        verify(envioCorreo, atLeastOnce()).enviar(correo.capture());
        Matcher m = SEIS_DIGITOS.matcher(correo.getValue().texto());
        assertTrue(m.find(), correo.getValue().texto());
        return m.group(1);
    }

    private static String otroCodigo(String codigo) {
        return codigo.equals("000000") ? "111111" : "000000";
    }

    @Nested
    @DisplayName("Confirmación del correo")
    class Correo {

        @Test
        @DisplayName("Envía el código, lo valida una sola vez y marca el correo como confirmado")
        void confirma() {
            CodigoVerificacionService.Desafio desafio = servicio.iniciarVerificacionCorreo(login, "ana");

            assertEquals(300, desafio.expiraEnSegundos());
            assertEquals(60, desafio.reenvioEnSegundos());
            assertFalse(desafio.destino().contains("ana.lopez"), "el correo se muestra enmascarado");
            String codigo = ultimoCodigo();

            CodigoVerificacionService.Verificado verificado = servicio.verificarCorreo(desafio.id(), codigo);
            assertSame(login, verificado.login());
            assertEquals("ana", verificado.usuarioLogin());
            assertTrue(usuario.getCorreoVerificado());
            assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(desafio.id(), codigo),
                    "un código no se acepta dos veces");
        }

        @Test
        @DisplayName("Varios inicios seguidos no llenan el correo: dentro de la espera reutiliza el código")
        void reutiliza() {
            CodigoVerificacionService.Desafio primero = servicio.iniciarVerificacionCorreo(login, "ana");
            reloj.avanzar(Duration.ofSeconds(20));
            CodigoVerificacionService.Desafio segundo = servicio.iniciarVerificacionCorreo(login, "ana");
            assertEquals(primero.id(), segundo.id());
            assertEquals(40, segundo.reenvioEnSegundos());
            verify(envioCorreo, times(1)).enviar(any());

            reloj.avanzar(Duration.ofSeconds(61));
            assertNotEquals(primero.id(), servicio.iniciarVerificacionCorreo(login, "ana").id());
            verify(envioCorreo, times(2)).enviar(any());
        }

        @Test
        @DisplayName("Código incorrecto: descuenta intentos y al quinto se agota")
        void intentos() {
            String id = servicio.iniciarVerificacionCorreo(login, "ana").id();
            String malo = otroCodigo(ultimoCodigo());

            CredencialesInvalidasException ex = assertThrows(CredencialesInvalidasException.class,
                    () -> servicio.verificarCorreo(id, malo));
            assertTrue(ex.getMessage().contains("te quedan 4 intentos"), ex.getMessage());
            for (int i = 0; i < 3; i++) {
                assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(id, "12a"));
            }
            ex = assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(id, null));
            assertTrue(ex.getMessage().contains("Se agotaron"), ex.getMessage());
            ex = assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(id, malo));
            assertTrue(ex.getMessage().contains("expiró"), ex.getMessage());
        }

        @Test
        @DisplayName("Código vencido, inexistente, de pago o de un cliente que ya no existe: no es válido")
        void invalidos() {
            String id = servicio.iniciarVerificacionCorreo(login, "ana").id();
            String codigo = ultimoCodigo();
            assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo("no-existe", codigo));

            when(loginRepository.findConUsuarioByUsuarioId(5L)).thenReturn(Optional.empty());
            assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(id, codigo));
            when(loginRepository.findConUsuarioByUsuarioId(5L)).thenReturn(Optional.of(login));

            reloj.avanzar(Duration.ofMinutes(6));
            assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(id, codigo));

            String pago = servicio.iniciarPago(5L, 1L, BigDecimal.TEN, "Recarga").id();
            assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(pago, ultimoCodigo()));
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarVerificacionCorreo(pago));
        }

        @Test
        @DisplayName("Sin correo registrado no se puede enviar el código")
        void sinCorreo() {
            usuario.setCorreo(" ");
            assertThrows(ValidacionNegocioException.class, () -> servicio.iniciarVerificacionCorreo(login, "ana"));
            usuario.setCorreo(null);
            assertThrows(ValidacionNegocioException.class, () -> servicio.iniciarVerificacionCorreo(login, "ana"));
            assertThrows(ValidacionNegocioException.class,
                    () -> servicio.iniciarVerificacionCorreo(LoginEntity.builder().build(), "ana"));
            verifyNoInteractions(envioCorreo);
        }

        @Test
        @DisplayName("Si el correo no sale, responde 503 sin dejar código pendiente")
        void correoFalla() {
            doThrow(new CorreoNoEnviadoException("caído", null)).when(envioCorreo).enviar(any());
            ExternalServiceException ex = assertThrows(ExternalServiceException.class,
                    () -> servicio.iniciarVerificacionCorreo(login, "ana"));
            assertTrue(ex.getMessage().contains("No fue posible enviar"));
        }

        @Test
        @DisplayName("Reenvío: respeta la espera, invalida el código anterior y tiene un máximo de envíos")
        void reenvio() {
            String id = servicio.iniciarVerificacionCorreo(login, "ana").id();
            String anterior = ultimoCodigo();
            ValidacionNegocioException espera = assertThrows(ValidacionNegocioException.class,
                    () -> servicio.reenviarVerificacionCorreo(id));
            assertTrue(espera.getMessage().contains("Espera 60 segundos"), espera.getMessage());

            reloj.avanzar(Duration.ofSeconds(60));
            assertEquals(id, servicio.reenviarVerificacionCorreo(id).id());
            String nuevo = ultimoCodigo();
            if (!nuevo.equals(anterior)) {
                assertThrows(CredencialesInvalidasException.class, () -> servicio.verificarCorreo(id, anterior));
            }
            reloj.avanzar(Duration.ofSeconds(60));
            servicio.reenviarVerificacionCorreo(id);
            reloj.avanzar(Duration.ofSeconds(60));
            ValidacionNegocioException maximo = assertThrows(ValidacionNegocioException.class,
                    () -> servicio.reenviarVerificacionCorreo(id));
            assertTrue(maximo.getMessage().contains("demasiados"), maximo.getMessage());

            assertNotNull(servicio.verificarCorreo(id, ultimoCodigo()));
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarVerificacionCorreo(id),
                    "un código ya usado no se reenvía");
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarVerificacionCorreo("no-existe"));
        }

        @Test
        @DisplayName("Reenvío: sin intentos o sin cliente ya no se reenvía")
        void reenvioInvalido() {
            String id = servicio.iniciarVerificacionCorreo(login, "ana").id();
            reloj.avanzar(Duration.ofSeconds(61));
            when(loginRepository.findConUsuarioByUsuarioId(5L)).thenReturn(Optional.empty());
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarVerificacionCorreo(id));

            desafios.get(id).setIntentos(5);
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarVerificacionCorreo(id));
        }
    }

    @Nested
    @DisplayName("Autorización de pagos")
    class Pagos {

        @Test
        @DisplayName("El código solo sirve para el mismo cliente, producto y monto, y una sola vez")
        void ligadoAlPago() {
            String id = servicio.iniciarPago(5L, 582L, new BigDecimal("50"), "Recarga Telcel").id();
            String codigo = ultimoCodigo();

            assertFalse(servicio.verificarPago(5L, id, codigo, 582L, new BigDecimal("100.00")), "otro monto");
            assertFalse(servicio.verificarPago(5L, id, codigo, 583L, new BigDecimal("50.00")), "otro producto");
            assertFalse(servicio.verificarPago(6L, id, codigo, 582L, new BigDecimal("50.00")), "otro cliente");
            assertFalse(servicio.verificarPago(5L, "no-existe", codigo, 582L, new BigDecimal("50.00")));
            assertFalse(servicio.verificarPago(5L, id, otroCodigo(codigo), 582L, new BigDecimal("50.00")));
            assertEquals(1, desafios.get(id).getIntentos());

            assertTrue(servicio.verificarPago(5L, id, codigo, 582L, new BigDecimal("50.00")), "50 = 50.00");
            assertFalse(servicio.verificarPago(5L, id, codigo, 582L, new BigDecimal("50.00")), "ya usado");
            assertFalse(servicio.verificarPago(5L, id, codigo, 582L, null));
        }

        @Test
        @DisplayName("Mismo pago: reutiliza el código vigente; otro pago invalida el anterior")
        void reutilizaOInvalida() {
            String id = servicio.iniciarPago(5L, 582L, BigDecimal.TEN, "Recarga").id();
            assertEquals(id, servicio.iniciarPago(5L, 582L, new BigDecimal("10.00"), "Recarga").id());
            verify(envioCorreo, times(1)).enviar(any());

            String otro = servicio.iniciarPago(5L, 582L, new BigDecimal("20"), "Recarga").id();
            assertNotEquals(id, otro);
            assertTrue(desafios.get(id).isUsado(), "el código del monto anterior ya no sirve");
            ArgumentCaptor<MensajeCorreo> correo = ArgumentCaptor.forClass(MensajeCorreo.class);
            verify(envioCorreo, times(2)).enviar(correo.capture());
            assertTrue(correo.getValue().texto().contains("Recarga"), "el correo dice qué se autoriza");
        }

        @Test
        @DisplayName("Cliente sin credenciales: no se envía código")
        void sinCredenciales() {
            when(loginRepository.findConUsuarioByUsuarioId(9L)).thenReturn(Optional.empty());
            assertThrows(CredencialesInvalidasException.class, () -> servicio.iniciarPago(9L, 1L, BigDecimal.ONE, "x"));
        }

        @Test
        @DisplayName("Reenvío del código de pago: solo el dueño y después de la espera")
        void reenvio() {
            String id = servicio.iniciarPago(5L, 582L, BigDecimal.TEN, "Recarga").id();
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarPago(6L, id));
            assertThrows(ValidacionNegocioException.class, () -> servicio.reenviarPago(5L, id));
            reloj.avanzar(Duration.ofSeconds(61));
            assertEquals(id, servicio.reenviarPago(5L, id).id());
            assertTrue(servicio.verificarPago(5L, id, ultimoCodigo(), 582L, BigDecimal.TEN));

            String registro = servicio.iniciarVerificacionCorreo(login, "ana").id();
            assertThrows(CredencialesInvalidasException.class, () -> servicio.reenviarPago(5L, registro));
        }
    }
}
