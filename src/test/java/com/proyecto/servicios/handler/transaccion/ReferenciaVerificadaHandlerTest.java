package com.proyecto.servicios.handler.transaccion;

import com.proyecto.servicios.entity.producto.ProductoCatalogoEntity;
import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import com.proyecto.servicios.enums.RolEnum;
import com.proyecto.servicios.exception.ReferenciaNoVerificadaException;
import com.proyecto.servicios.model.transaccion.request.TransaccionRequest;
import com.proyecto.servicios.repositorys.transaccion.VerificacionReferenciaRepository;
import com.proyecto.servicios.security.UsuarioAutenticado;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("Pruebas Unitarias - Pago de servicio con referencia validada")
class ReferenciaVerificadaHandlerTest {

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-19T18:00:00Z"), ZoneOffset.UTC);
    private static final String FOLIO = "0b9f6c1e-4a3d-4e2b-9a7c-5d1e2f3a4b5c";

    private final VerificacionReferenciaRepository repositorio = mock(VerificacionReferenciaRepository.class);
    private final ReferenciaVerificadaHandler handler = new ReferenciaVerificadaHandler(repositorio, RELOJ);

    private static ContextoTransaccion contexto(int tipoFront, String referencia, String folio) {
        TransaccionRequest request = TransaccionRequest.builder().idServicio(108).idProducto(205L)
                .referencia(referencia).folioVerificacion(folio).build();
        ContextoTransaccion ctx = new ContextoTransaccion(request, new UsuarioAutenticado(7L, "ana", RolEnum.CLIENTE));
        ctx.setProducto(ProductoCatalogoEntity.builder().idProducto(205L).idServicio(108).tipoFront(tipoFront).build());
        return ctx;
    }

    private void verificacion(boolean valida, int servicio, String referencia, OffsetDateTime expira) {
        when(repositorio.findByFolioAndUsuarioId(FOLIO, 7L)).thenReturn(Optional.of(VerificacionReferenciaEntity.builder()
                .folio(FOLIO).usuarioId(7L).valida(valida).idServicio(servicio).referencia(referencia).expiraEn(expira).build()));
    }

    @Test
    @DisplayName("Las recargas no requieren folio")
    void recargaNoRequiereFolio() {
        ContextoTransaccion recarga = contexto(1, null, null);
        assertDoesNotThrow(() -> handler.manejar(recarga));
        verifyNoInteractions(repositorio);
    }

    @Test
    @DisplayName("Un pago de servicio sin folio no continúa")
    void pagoSinFolio() {
        ContextoTransaccion sinFolio = contexto(2, "5610440665", null);
        assertThrows(ReferenciaNoVerificadaException.class, () -> handler.manejar(sinFolio));
    }

    @Test
    @DisplayName("Folio de otro cliente o inexistente")
    void folioAjeno() {
        when(repositorio.findByFolioAndUsuarioId(anyString(), anyLong())).thenReturn(Optional.empty());

        ContextoTransaccion folioAjeno = contexto(2, "5610440665", FOLIO);
        assertThrows(ReferenciaNoVerificadaException.class, () -> handler.manejar(folioAjeno));
    }

    @Test
    @DisplayName("Folio válido y vigente de la misma referencia y servicio: continúa")
    void folioValido() {
        verificacion(true, 108, "5610440665", OffsetDateTime.now(RELOJ).plusMinutes(5));

        ContextoTransaccion conFolio = contexto(2, "5610440665", FOLIO);
        assertDoesNotThrow(() -> handler.manejar(conFolio));
    }

    @Test
    @DisplayName("Se rechaza si la referencia cambió, si era inválida o si el folio venció")
    void folioQueNoCorresponde() {
        ContextoTransaccion otraReferencia = contexto(2, "9999999999", FOLIO);
        ContextoTransaccion mismaReferencia = contexto(2, "5610440665", FOLIO);

        verificacion(true, 108, "5610440665", OffsetDateTime.now(RELOJ).plusMinutes(5));
        assertThrows(ReferenciaNoVerificadaException.class, () -> handler.manejar(otraReferencia));

        verificacion(false, 108, "5610440665", OffsetDateTime.now(RELOJ).plusMinutes(5));
        assertThrows(ReferenciaNoVerificadaException.class, () -> handler.manejar(mismaReferencia));

        verificacion(true, 108, "5610440665", OffsetDateTime.now(RELOJ).minusSeconds(1));
        ReferenciaNoVerificadaException vencida = assertThrows(ReferenciaNoVerificadaException.class,
                () -> handler.manejar(mismaReferencia));
        assertTrue(vencida.getMessage().contains("venció"));
    }
}
