package com.proyecto.servicios.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.CanalSeguroGestoPagoException;
import com.proyecto.servicios.exception.CifradoGestoPagoException;
import com.proyecto.servicios.exception.ExternalServiceAuthException;
import com.proyecto.servicios.exception.ExternalServiceException;
import com.proyecto.servicios.exception.ExternalServiceTimeoutException;
import com.proyecto.servicios.exception.ReferenciaInvalidaException;
import com.proyecto.servicios.exception.TokenGestoPagoException;
import com.proyecto.servicios.handler.transaccion.TokenHandler;
import com.proyecto.servicios.model.referencia.request.VerificarReferenciaRequest;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.VerificacionReferenciaRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import com.proyecto.servicios.service.Impl.ReferenciaServiceImpl;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import com.proyecto.servicios.util.GestoPagoXmlParser;
import feign.Request;
import feign.RetryableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import javax.net.ssl.SSLHandshakeException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Fallos de comunicación con {@code verifyReference.do} y casos de datos incompletos en la validación de referencias.
 */
@DisplayName("Pruebas Unitarias - Validación de referencias (fallos del proveedor)")
class ReferenciaServiceImplCasosTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-26T18:00:00Z"), ZoneOffset.UTC);
    private static final GestoPagoCifrador CIFRADOR =
            new GestoPagoCifrador("HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA=", "p5ldmBPdd/9pjC0bDC/nSg==");

    private final ProductoCatalogoRepository productos = mock(ProductoCatalogoRepository.class);
    private final VerificacionReferenciaRepository verificaciones = mock(VerificacionReferenciaRepository.class);
    private final GestoPagoTransaccionClient cliente = mock(GestoPagoTransaccionClient.class);
    private final TokenHandler tokenHandler = mock(TokenHandler.class);
    private final UsuarioAutenticado ana = new UsuarioAutenticado(7L, "ana", RolEnum.CLIENTE);
    private final VerificarReferenciaRequest peticion = VerificarReferenciaRequest.builder()
            .idProducto(205L).idServicio(108).referencia(" 5610440665 ").build();

    private ReferenciaServiceImpl servicio;

    @BeforeEach
    void setUp() {
        servicio = crear(new ObjectMapper());
        when(tokenHandler.tokenVigente()).thenReturn("token-del-dia");
        when(tokenHandler.renovarToken()).thenReturn("token-nuevo");
        when(productos.findByIdServicio(108)).thenReturn(List.of(
                ProductoCatalogoEntity.builder().idProducto(205L).idServicio(108).tipoFront(2).tipoReferencia("c").build(),
                ProductoCatalogoEntity.builder().idProducto(272L).idServicio(108).tipoFront(4).tipoReferencia("c").build()));
    }

    private ReferenciaServiceImpl crear(ObjectMapper objectMapper) {
        return new ReferenciaServiceImpl(productos, verificaciones, cliente, CIFRADOR, tokenHandler, new GestoPagoXmlParser(),
                new EnriquecedorCatalogo("https://img.test"), objectMapper, RELOJ, 15);
    }

    private static RetryableException sinRespuesta(Throwable causa) {
        return new RetryableException(-1, "fallo de red", Request.HttpMethod.POST, causa, (Long) null,
                Request.create(Request.HttpMethod.POST, "/verifyReference.do", Map.of(), new byte[0], StandardCharsets.UTF_8, null));
    }

    @Test
    @DisplayName("Token rechazado dos veces (aun renovado): TokenGestoPagoException y no se guarda la consulta")
    void tokenRechazado() {
        when(cliente.verifyReference(anyString(), anyMap())).thenThrow(new ExternalServiceAuthException("EXPIRED", 403));

        assertThrows(TokenGestoPagoException.class, () -> servicio.verificar(peticion, ana));

        verify(cliente).verifyReference(eq("Bearer token-del-dia"), anyMap());
        verify(cliente).verifyReference(eq("Bearer token-nuevo"), anyMap());
        verify(verificaciones, never()).save(any());
    }

    @Test
    @DisplayName("Error HTTP del proveedor: 502 que indica el estado original")
    void errorHttp() {
        when(cliente.verifyReference(anyString(), anyMap())).thenThrow(new ExternalServiceException("caído", 500));

        ExternalServiceException ex = assertThrows(ExternalServiceException.class, () -> servicio.verificar(peticion, ana));

        assertEquals(502, ex.getStatusCode());
        assertTrue(ex.getMessage().contains("HTTP 500"), ex.getMessage());
    }

    @Test
    @DisplayName("Falla del handshake TLS: canal seguro no disponible")
    void falloTls() {
        when(cliente.verifyReference(anyString(), anyMap())).thenThrow(sinRespuesta(new SSLHandshakeException("PKIX")));

        assertThrows(CanalSeguroGestoPagoException.class, () -> servicio.verificar(peticion, ana));
    }

    @Test
    @DisplayName("Sin respuesta a tiempo: timeout para que el cliente reintente")
    void timeout() {
        when(cliente.verifyReference(anyString(), anyMap())).thenThrow(sinRespuesta(new java.net.SocketTimeoutException("Read timed out")));

        ExternalServiceTimeoutException ex = assertThrows(ExternalServiceTimeoutException.class,
                () -> servicio.verificar(peticion, ana));
        assertInstanceOf(RetryableException.class, ex.getCause(), "se conserva la causa para diagnosticar");
    }

    @Test
    @DisplayName("Si el payload no se puede serializar no se envía nada al proveedor")
    void errorAlSerializar() throws Exception {
        ObjectMapper roto = mock(ObjectMapper.class);
        when(roto.writeValueAsString(any())).thenThrow(new JsonProcessingException("sin serializador") { });
        ReferenciaServiceImpl conMapperRoto = crear(roto);

        assertThrows(CifradoGestoPagoException.class, () -> conMapperRoto.verificar(peticion, ana));
        verifyNoInteractions(cliente);
    }

    @Test
    @DisplayName("El texto del proveedor se guarda recortado a 300 caracteres; sin nombre de servicio se usa su id")
    void textoLargoYServicioSinNombre() {
        String largo = "x".repeat(400);
        when(cliente.verifyReference(anyString(), anyMap()))
                .thenReturn("<RESPONSE><MENSAJE><CODIGO>02</CODIGO><TEXTO>" + largo + "</TEXTO></MENSAJE></RESPONSE>");

        ReferenciaInvalidaException ex = assertThrows(ReferenciaInvalidaException.class, () -> servicio.verificar(peticion, ana));

        ArgumentCaptor<VerificacionReferenciaEntity> guardada = ArgumentCaptor.forClass(VerificacionReferenciaEntity.class);
        verify(verificaciones).save(guardada.capture());
        assertEquals(300, guardada.getValue().getMensajeRespuesta().length());
        assertTrue(ex.getMessage().contains("el servicio 108"), ex.getMessage());
        assertEquals("5610440665", guardada.getValue().getReferencia());
    }

    @Test
    @DisplayName("Respuesta válida sin TEXTO: se acepta con el mensaje vacío y el saldo nulo")
    void validaSinTexto() {
        when(cliente.verifyReference(anyString(), anyMap())).thenReturn("<RESPONSE><MENSAJE><CODIGO>01</CODIGO></MENSAJE></RESPONSE>");

        var r = servicio.verificar(peticion, ana);

        assertTrue(r.isConsultadaEnLinea());
        assertNull(r.getMensaje());
        assertNull(r.getSaldo());
    }

    @Test
    @DisplayName("Un token de cliente sin id no puede validar referencias")
    void clienteSinId() {
        UsuarioAutenticado sinId = new UsuarioAutenticado(null, "ana", RolEnum.CLIENTE);

        assertThrows(AccesoDenegadoException.class, () -> servicio.verificar(peticion, sinId));
        verifyNoInteractions(productos);
    }
}
