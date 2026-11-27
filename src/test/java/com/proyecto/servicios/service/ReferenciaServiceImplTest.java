package com.proyecto.servicios.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.client.GestoPagoTransaccionClient;
import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.AccesoDenegadoException;
import com.proyecto.servicios.exception.ExternalServiceAuthException;
import com.proyecto.servicios.exception.ProductoNoDisponibleException;
import com.proyecto.servicios.exception.ReferenciaInvalidaException;
import com.proyecto.servicios.exception.ValidacionNegocioException;
import com.proyecto.servicios.handler.transaccion.TokenHandler;
import com.proyecto.servicios.model.referencia.request.VerificarReferenciaRequest;
import com.proyecto.servicios.model.referencia.response.VerificacionReferenciaResponse;
import com.proyecto.servicios.repositorys.producto.ProductoCatalogoRepository;
import com.proyecto.servicios.repositorys.transaccion.VerificacionReferenciaRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import com.proyecto.servicios.security.gestopago.GestoPagoCifrador;
import com.proyecto.servicios.service.Impl.ReferenciaServiceImpl;
import com.proyecto.servicios.util.EnriquecedorCatalogo;
import com.proyecto.servicios.util.GestoPagoXmlParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Pruebas Unitarias - Validación de referencias (verifyReference)")
class ReferenciaServiceImplTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-19T18:00:00Z"), ZoneOffset.UTC);
    /** Par de prueba publicado en la documentación de GestoPago. */
    private static final GestoPagoCifrador CIFRADOR =
            new GestoPagoCifrador("HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA=", "p5ldmBPdd/9pjC0bDC/nSg==");
    private static final String XML_VALIDA = "<?xml version='1.0' encoding='UTF-8'?><RESPONSE><MENSAJE><CODIGO>01</CODIGO>"
            + "<TEXTO>Referencia Valida</TEXTO><SALDO>1034.5</SALDO></MENSAJE></RESPONSE>";
    private static final String XML_INVALIDA = "<RESPONSE><MENSAJE><CODIGO>02</CODIGO><TEXTO>Invalid Reference</TEXTO></MENSAJE></RESPONSE>";

    private final ProductoCatalogoRepository productos = mock(ProductoCatalogoRepository.class);
    private final VerificacionReferenciaRepository verificaciones = mock(VerificacionReferenciaRepository.class);
    private final GestoPagoTransaccionClient cliente = mock(GestoPagoTransaccionClient.class);
    private final TokenHandler tokenHandler = mock(TokenHandler.class);
    private final UsuarioAutenticado ana = new UsuarioAutenticado(7L, "ana", RolEnum.CLIENTE);

    private ReferenciaServiceImpl servicio;

    @BeforeEach
    void setUp() {
        servicio = new ReferenciaServiceImpl(productos, verificaciones, cliente, CIFRADOR, tokenHandler, new GestoPagoXmlParser(),
                new EnriquecedorCatalogo("https://img.test"), new ObjectMapper(), RELOJ, 15);
        when(tokenHandler.tokenVigente()).thenReturn("token-del-dia");
    }

    private static ProductoCatalogoEntity producto(long id, int servicio, int tipoFront, String tipoReferencia) {
        return ProductoCatalogoEntity.builder().idProducto(id).idServicio(servicio).tipoFront(tipoFront)
                .tipoReferencia(tipoReferencia).servicio("Servicio " + servicio).producto("Producto " + id).build();
    }

    private static VerificarReferenciaRequest peticion(long idProducto, int idServicio, String referencia) {
        return VerificarReferenciaRequest.builder().idProducto(idProducto).idServicio(idServicio).referencia(referencia).build();
    }

    private VerificacionReferenciaEntity guardada() {
        ArgumentCaptor<VerificacionReferenciaEntity> captor = ArgumentCaptor.forClass(VerificacionReferenciaEntity.class);
        verify(verificaciones).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Servicio con consulta en línea: envía el payload cifrado con el producto de consulta y devuelve folio y saldo")
    void referenciaValidaEnLinea() {
        when(productos.findByIdServicio(108)).thenReturn(List.of(producto(205, 108, 2, "b"), producto(272, 108, 4, "b")));
        when(cliente.verifyReference(eq("Bearer token-del-dia"), anyMap())).thenReturn(XML_VALIDA);

        VerificacionReferenciaResponse r = servicio.verificar(peticion(205, 108, "5610440665"), ana);

        assertNotNull(r.getFolioVerificacion());
        assertTrue(r.isConsultadaEnLinea());
        assertEquals(new BigDecimal("1034.5"), r.getSaldo());
        assertEquals(205L, r.getIdProductoPago());
        assertEquals("https://img.test/servicios/108.png", r.getLogoUrl());
        assertEquals(OffsetDateTime.now(RELOJ).plusMinutes(15), r.getExpiraEn());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, ?>> formulario = ArgumentCaptor.forClass(Map.class);
        verify(cliente).verifyReference(anyString(), formulario.capture());
        String esperado = CIFRADOR.cifrar("{\"idProducto\":272,\"idServicio\":108,\"referencia\":\"5610440665\"}");
        assertEquals(esperado, formulario.getValue().get("signed"));
        assertEquals(String.valueOf(RELOJ.millis()), formulario.getValue().get("random"));

        VerificacionReferenciaEntity v = guardada();
        assertTrue(v.isValida());
        assertEquals(7L, v.getUsuarioId());
        assertEquals(XML_VALIDA, v.getRespuestaGestoPago());
    }

    @Test
    @DisplayName("GestoPago dice que no es válida: se registra la consulta y se informa el motivo sin folio")
    void referenciaInvalidaEnLinea() {
        when(productos.findByIdServicio(108)).thenReturn(List.of(producto(205, 108, 2, "b"), producto(272, 108, 4, "b")));
        when(cliente.verifyReference(anyString(), anyMap())).thenReturn(XML_INVALIDA);

        VerificarReferenciaRequest invalida = peticion(272, 108, "000000000");
        ReferenciaInvalidaException ex = assertThrows(ReferenciaInvalidaException.class,
                () -> servicio.verificar(invalida, ana));

        assertEquals("02", ex.getCodigoProveedor());
        assertTrue(ex.getMessage().contains("Invalid Reference"), ex.getMessage());
        assertFalse(guardada().isValida());
    }

    @Test
    @DisplayName("Servicio sin consulta en línea: solo se valida el formato y no se llama a GestoPago")
    void sinConsultaEnLinea() {
        when(productos.findByIdServicio(76)).thenReturn(List.of(producto(205, 76, 2, "b")));

        VerificacionReferenciaResponse r = servicio.verificar(peticion(205, 76, "25720381"), ana);

        assertFalse(r.isConsultadaEnLinea());
        assertNotNull(r.getFolioVerificacion());
        assertNull(r.getSaldo());
        verifyNoInteractions(cliente);
    }

    @Test
    @DisplayName("Código de barras con letras se rechaza por formato antes de consultar")
    void codigoDeBarrasConLetras() {
        when(productos.findByIdServicio(187)).thenReturn(List.of(producto(656, 187, 2, "c"), producto(657, 187, 4, "c")));

        VerificarReferenciaRequest sinVerificacionEnLinea = peticion(656, 187, "ABC123");
        assertThrows(ReferenciaInvalidaException.class, () -> servicio.verificar(sinVerificacionEnLinea, ana));
        verifyNoInteractions(cliente);
        verify(verificaciones, never()).save(any());
    }

    @Test
    @DisplayName("Token expirado: se renueva una vez y se repite la consulta")
    void tokenExpirado() {
        when(productos.findByIdServicio(108)).thenReturn(List.of(producto(272, 108, 4, "b")));
        when(cliente.verifyReference(eq("Bearer token-del-dia"), anyMap())).thenThrow(new ExternalServiceAuthException("EXPIRED", 403));
        when(tokenHandler.renovarToken()).thenReturn("token-nuevo");
        when(cliente.verifyReference(eq("Bearer token-nuevo"), anyMap())).thenReturn(XML_VALIDA);

        assertTrue(servicio.verificar(peticion(272, 108, "5610440665"), ana).isConsultadaEnLinea());
        verify(tokenHandler).renovarToken();
    }

    @Test
    @DisplayName("Código 05 u otro distinto de 01/02: falla del proveedor (502), no referencia inválida, y sin pedir otro token")
    void codigoInesperadoEsFallaDelProveedor() {
        when(productos.findByIdServicio(108)).thenReturn(List.of(producto(272, 108, 4, "b")));
        when(cliente.verifyReference(anyString(), anyMap()))
                .thenReturn("<RESPONSE><MENSAJE><CODIGO>05</CODIGO><TEXTO>Origen Valido</TEXTO></MENSAJE></RESPONSE>");

        VerificarReferenciaRequest conCodigo05 = peticion(272, 108, "5610440665");
        com.proyecto.servicios.exception.ExternalServiceException ex = assertThrows(
                com.proyecto.servicios.exception.ExternalServiceException.class,
                () -> servicio.verificar(conCodigo05, ana));

        assertEquals(502, ex.getStatusCode());
        assertTrue(ex.getMessage().contains("05"), ex.getMessage());
        verify(verificaciones, never()).save(any());
        verify(tokenHandler, never()).renovarToken();
    }

    @Test
    @DisplayName("Rechaza recargas, productos inexistentes y al ejecutivo")
    void casosNoPermitidos() {
        when(productos.findByIdServicio(133)).thenReturn(List.of(producto(582, 133, 1, "a")));
        when(productos.findByIdServicio(999)).thenReturn(List.of());
        UsuarioAutenticado ejecutivo = new UsuarioAutenticado(null, "ejecutivo", RolEnum.EJECUTIVO);
        VerificarReferenciaRequest recarga = peticion(582, 133, "5555555551");
        VerificarReferenciaRequest inexistente = peticion(1, 999, "123");

        assertThrows(ValidacionNegocioException.class, () -> servicio.verificar(recarga, ana));
        assertThrows(ProductoNoDisponibleException.class, () -> servicio.verificar(inexistente, ana));
        assertThrows(AccesoDenegadoException.class, () -> servicio.verificar(recarga, ejecutivo));
        verifyNoInteractions(cliente);
    }
}
