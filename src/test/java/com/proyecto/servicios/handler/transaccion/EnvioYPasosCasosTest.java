package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.ExternalServiceAuthException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.SaldoInsuficienteException;
import com.proyecto.servicios.exception.TokenGestoPagoException;
import com.proyecto.servicios.model.gestopago.GestoPagoTxResultado;
import com.proyecto.servicios.model.gestopago.SendTxPayload;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.util.GestoPagoXmlParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Casos del envío a GestoPago que no cubre {@link ResultadoYEnvioHandlerTest} (confirmTx exitoso, respuesta vacía,
 * estados HTTP sin resultado y token rechazado dos veces), más el nodo de saldo y el interpretador del resultado.
 */
@DisplayName("Pruebas Unitarias - Envío a GestoPago, saldo y resultado (casos adicionales)")
class EnvioYPasosCasosTest {

    private static final String XML_EXITO = "<RESPONSE><NUM_AUTORIZACION>100024988</NUM_AUTORIZACION>"
            + "<MENSAJE><CODIGO>01</CODIGO><TEXTO>ok</TEXTO></MENSAJE></RESPONSE>";

    @Nested
    @DisplayName("EnvioTransaccionHandler")
    class Envio {

        private final RegistroTransaccion registro = mock(RegistroTransaccion.class);
        private final GestoPagoTransaccionClient cliente = mock(GestoPagoTransaccionClient.class);
        private final TokenHandler tokenHandler = mock(TokenHandler.class);
        private final EnvioTransaccionHandler envio = new EnvioTransaccionHandler(cliente, tokenHandler, new GestoPagoXmlParser(), registro);
        private ContextoTransaccion ctx;

        @BeforeEach
        void setUp() {
            ctx = new ContextoTransaccion(null, new UsuarioAutenticado(1L, "ana", RolEnum.CLIENTE));
            ctx.setTransaccionId(7L);
            ctx.setPayload(SendTxPayload.builder().upc("TXABC").build());
            ctx.setRandom("1");
            ctx.setPeticionCifrada("cifrado==");
            ctx.setToken("token");
        }

        @Test
        @DisplayName("confirmTx exitoso deja el resultado de la confirmación en el contexto")
        void confirmarExitoso() {
            when(cliente.confirmTx(eq("Bearer token"), anyMap())).thenReturn(XML_EXITO);

            envio.confirmar(ctx);

            assertTrue(ctx.getResultado().confirmaAplicada());
            verify(cliente, never()).sendTx(anyString(), anyMap());
        }

        @Test
        @DisplayName("Respuesta vacía (sin XML): el resultado queda incierto y el monto sigue retenido")
        void respuestaVacia() {
            when(cliente.sendTx(anyString(), anyMap())).thenReturn(null);

            envio.manejar(ctx);

            assertNull(ctx.getResultado());
            assertNull(ctx.getRespuestaXml());
            verifyNoInteractions(registro);
        }

        @Test
        @DisplayName("Un estado que no es 4xx (ej. 302 o 503) no libera el monto: el resultado queda incierto")
        void estadosSinResultado() {
            when(cliente.sendTx(anyString(), anyMap()))
                    .thenThrow(new ExternalServiceException("redirección", 302))
                    .thenThrow(new ExternalServiceException("no disponible", 503));

            envio.manejar(ctx);
            assertNull(ctx.getResultado());
            envio.manejar(ctx);
            assertNull(ctx.getResultado());

            verifyNoInteractions(registro);
        }

        @Test
        @DisplayName("Token rechazado aun después de renovarlo: en sendTx se libera el monto; en confirmTx no")
        void tokenRechazadoDosVeces() {
            ExternalServiceAuthException rechazo = new ExternalServiceAuthException("EXPIRED", 403);
            when(cliente.sendTx(anyString(), anyMap())).thenThrow(rechazo);
            when(cliente.confirmTx(anyString(), anyMap())).thenThrow(rechazo);

            assertThrows(TokenGestoPagoException.class, () -> envio.manejar(ctx));
            verify(registro).registrarRechazada(7L, null, null);
            verify(tokenHandler).renovar(ctx);

            clearInvocations(registro);
            assertThrows(TokenGestoPagoException.class, () -> envio.confirmar(ctx));
            verifyNoInteractions(registro);
        }

        @Test
        @DisplayName("Sin payload (confirmación de una transacción guardada) se identifica por el id de la transacción")
        void sinPayload() {
            ctx.setPayload(null);
            when(cliente.confirmTx(anyString(), anyMap())).thenReturn(XML_EXITO);

            envio.confirmar(ctx);

            assertTrue(ctx.getResultado().esExitosa());
        }
    }

    @Nested
    @DisplayName("SaldoHandler")
    class Saldo {

        private final SaldoHandler handler = new SaldoHandler();

        private static ContextoTransaccion contexto(String disponible, String monto) {
            ContextoTransaccion ctx = new ContextoTransaccion(TransaccionRequest.builder().monto(new BigDecimal(monto)).build(),
                    new UsuarioAutenticado(1L, "ana", RolEnum.CLIENTE));
            ctx.setSaldoDisponibleInicial(disponible == null ? null : new BigDecimal(disponible));
            return ctx;
        }

        @Test
        @DisplayName("Con saldo suficiente (incluso exacto) continúa")
        void suficiente() {
            assertDoesNotThrow(() -> handler.manejar(contexto("10.00", "10")));
        }

        @Test
        @DisplayName("Saldo insuficiente o desconocido (nulo = 0): rechaza con ambos montos a 2 decimales")
        void insuficiente() {
            ContextoTransaccion poco = contexto("9.999", "10");
            ContextoTransaccion sinSaldo = contexto(null, "0.5");

            SaldoInsuficienteException ex = assertThrows(SaldoInsuficienteException.class, () -> handler.manejar(poco));
            assertTrue(ex.getMessage().contains("$10.00"), ex.getMessage());
            SaldoInsuficienteException cero = assertThrows(SaldoInsuficienteException.class, () -> handler.manejar(sinSaldo));
            assertTrue(cero.getMessage().contains("disponible $0.00"), cero.getMessage());
        }
    }

    @Nested
    @DisplayName("GestoPagoTxResultado")
    class Resultado {

        private static GestoPagoTxResultado con(String codigo, String autorizacion) {
            return GestoPagoTxResultado.builder().codigo(codigo).numAutorizacion(autorizacion).build();
        }

        @Test
        @DisplayName("confirmTx: 06 (aplicada anteriormente) con autorización positiva cuenta como aplicada")
        void aplicadaAnteriormente() {
            assertTrue(con("06", " 123 ").confirmaAplicada());
        }

        @Test
        @DisplayName("Autorización ausente, en cero o no numérica no confirma la aplicación")
        void autorizacionInvalida() {
            assertFalse(con("01", null).confirmaAplicada());
            assertFalse(con("01", "0").confirmaAplicada());
            assertFalse(con("01", "ABC").confirmaAplicada());
            assertFalse(con("02", "123").confirmaAplicada());
        }
    }
}
