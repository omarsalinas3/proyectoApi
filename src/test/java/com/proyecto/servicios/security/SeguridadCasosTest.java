package com.proyecto.servicios.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTDecodeException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.NoAutenticadoException;
import com.proyecto.servicios.model.cliente.request.ClienteBusquedaRequest;
import com.proyecto.servicios.model.cliente.request.CuentaBusquedaRequest;
import com.proyecto.servicios.service.ClienteService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Casos de seguridad que no cubren las pruebas de cada clase: principal ajeno en el contexto, búsquedas sobre el
 * propio registro, operaciones solo para ejecutivos, secretos TOTP inválidos y tokens JWT firmados con la clave
 * correcta pero con claims manipulados.
 */
@DisplayName("Pruebas Unitarias - Seguridad (casos límite)")
class SeguridadCasosTest {

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private static void autenticar(Object principal) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    @Nested
    @DisplayName("ControlAcceso")
    class Acceso {

        private final ControlAcceso control = new ControlAcceso(mock(ClienteService.class));
        private final UsuarioAutenticado ana = new UsuarioAutenticado(5L, "ana", RolEnum.CLIENTE);
        private final UsuarioAutenticado ejecutivo = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);

        @Test
        @DisplayName("Un principal que no es UsuarioAutenticado (ej. anónimo) se trata como no autenticado")
        void principalAjeno() {
            autenticar("anonymousUser");
            assertThrows(NoAutenticadoException.class, control::usuarioActual);
        }

        @Test
        @DisplayName("Un cliente no puede acceder a un id nulo")
        void clienteIdNulo() {
            autenticar(ana);
            assertThrows(AccesoDenegadoException.class, () -> control.validarAccesoCliente(null));
        }

        @Test
        @DisplayName("Buscar su propio id (cliente o cuentas) se permite y conserva el filtro")
        void busquedasPropias() {
            autenticar(ana);
            ClienteBusquedaRequest clientes = ClienteBusquedaRequest.builder().id(5L).build();
            CuentaBusquedaRequest cuentas = CuentaBusquedaRequest.builder().clienteId(5L).build();

            assertEquals(5L, control.limitarBusquedaClientes(clientes).getId());
            assertEquals(5L, control.limitarBusquedaCuentas(cuentas).getClienteId());
        }

        @Test
        @DisplayName("Operaciones de ejecutivo: el cliente recibe 403 y el ejecutivo pasa")
        void rolEjecutivo() {
            autenticar(ana);
            assertThrows(AccesoDenegadoException.class, control::validarRolEjecutivo);

            autenticar(ejecutivo);
            assertDoesNotThrow(control::validarRolEjecutivo);
        }
    }

    @Nested
    @DisplayName("TotpGenerador")
    class Totp {

        private final TotpGenerador totp = new TotpGenerador();

        @Test
        @DisplayName("Sin secreto o con un código que no son 6 dígitos no se verifica nada")
        void entradasInvalidas() {
            Instant ahora = Instant.now();
            String secreto = totp.generarSecreto();
            assertTrue(totp.verificar(null, "123456", null, ahora).isEmpty());
            assertTrue(totp.verificar(secreto, null, null, ahora).isEmpty());
            assertTrue(totp.verificar(secreto, "12345", null, ahora).isEmpty());
        }

        @Test
        @DisplayName("Un secreto con caracteres fuera de Base32 se rechaza")
        void secretoInvalido() {
            Instant ahora = Instant.now();
            assertThrows(IllegalArgumentException.class, () -> totp.verificar("ABC1!", "123456", null, ahora));
        }

        @Test
        @DisplayName("El secreto acepta minúsculas, espacios y relleno '=' como lo muestran algunas apps")
        void secretoConFormato() {
            Instant ahora = Instant.parse("2026-11-26T18:00:00Z");
            String secreto = totp.generarSecreto();
            String codigo = totp.codigoEn(secreto, ahora);
            String formateado = secreto.toLowerCase().replaceAll("(.{4})", "$1 ") + "==";

            assertTrue(totp.verificar(formateado, codigo, null, ahora).isPresent());
        }
    }

    @Nested
    @DisplayName("JwtService")
    class Jwt {

        private static final String SECRETO = "clave-de-pruebas-de-al-menos-32-bytes!!";
        private final JwtService jwt = new JwtService(SECRETO, 30);

        private String firmado(com.auth0.jwt.JWTCreator.Builder builder) {
            return builder.withIssuer("proyecto-servicios").withExpiresAt(Instant.now().plusSeconds(60))
                    .sign(Algorithm.HMAC256(SECRETO.getBytes(StandardCharsets.UTF_8)));
        }

        @Test
        @DisplayName("Sin secreto configurado usa una clave aleatoria: sus tokens no los acepta otra instancia")
        void secretoNulo() {
            JwtService a = new JwtService(null, 30);
            JwtService b = new JwtService(null, 30);
            String token = a.generarToken(new UsuarioAutenticado(1L, "ana", RolEnum.CLIENTE));

            assertEquals("ana", a.validarToken(token).username());
            assertThrows(JWTVerificationException.class, () -> b.validarToken(token));
        }

        @Test
        @DisplayName("Token con la firma correcta pero sin rol o con un rol inexistente se rechaza")
        void rolInvalido() {
            String sinRol = firmado(JWT.create().withSubject("ana").withClaim("cid", 1L));
            String rolInventado = firmado(JWT.create().withSubject("ana").withClaim("rol", "ADMIN").withClaim("cid", 1L));

            assertThrows(JWTDecodeException.class, () -> jwt.validarToken(sinRol));
            assertThrows(JWTDecodeException.class, () -> jwt.validarToken(rolInventado));
        }

        @Test
        @DisplayName("Un token de CLIENTE sin id de cliente se rechaza; uno de EJECUTIVO no lo necesita")
        void clienteSinId() {
            String clienteSinId = firmado(JWT.create().withSubject("ana").withClaim("rol", "CLIENTE"));
            String ejecutivo = firmado(JWT.create().withSubject("ejecutivo").withClaim("rol", "EJECUTIVO"));

            assertThrows(JWTDecodeException.class, () -> jwt.validarToken(clienteSinId));
            assertEquals(RolEnum.EJECUTIVO, jwt.validarToken(ejecutivo).rol());
        }
    }
}
