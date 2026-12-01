package com.proyecto.servicios.service;

import com.proyecto.servicios.controller.CatalogoController;
import com.proyecto.servicios.model.catalogo.DisponibilidadRequest;
import com.proyecto.servicios.model.catalogo.DisponibilidadResponse;
import com.proyecto.servicios.repositorys.cliente.LoginRepository;
import com.proyecto.servicios.repositorys.cliente.UsuarioRepository;
import com.proyecto.servicios.util.CatalogoCodigosPostales;
import com.proyecto.servicios.util.CryptoService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Disponibilidad de correo y usuario para el registro")
class DisponibilidadRegistroServiceTest {

    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final LoginRepository logins = mock(LoginRepository.class);
    private final CryptoService crypto = mock(CryptoService.class);
    private final DisponibilidadRegistroService servicio = new DisponibilidadRegistroService(usuarios, logins, crypto);
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("El correo se compara en minúsculas y sin espacios, igual que en el alta")
    void correoRegistrado() {
        when(usuarios.existsByCorreo("ana.lopez@gmail.com")).thenReturn(true);

        DisponibilidadResponse r = servicio.consultar(new DisponibilidadRequest(" Ana.Lopez@Gmail.com ", null));

        assertFalse(r.correoDisponible());
        assertNull(r.usernameDisponible());
        verify(logins, never()).existsByUsernameHash(anyString());
    }

    @Test
    @DisplayName("El usuario se busca por su hash de búsqueda")
    void usuarioLibreYCorreoLibre() {
        when(crypto.hashBusqueda("carlos95")).thenReturn("h-carlos95");
        when(logins.existsByUsernameHash("h-carlos95")).thenReturn(false);

        DisponibilidadResponse r = servicio.consultar(new DisponibilidadRequest("nuevo@gmail.com", "carlos95"));

        assertTrue(r.correoDisponible());
        assertTrue(r.usernameDisponible());
    }

    @Test
    @DisplayName("La petición exige al menos un dato y valida su formato")
    void validaciones() {
        assertEquals(1, validator.validate(new DisponibilidadRequest(null, null)).size());
        assertEquals(1, validator.validate(new DisponibilidadRequest("no-es-correo", null)).size());
        assertEquals(1, validator.validate(new DisponibilidadRequest(null, "a b")).size());
        assertTrue(validator.validate(new DisponibilidadRequest("ana@gmail.com", "ana.lopez")).isEmpty());
    }

    @Test
    @DisplayName("El controlador responde sin caché con la disponibilidad")
    void controlador() {
        when(usuarios.existsByCorreo("ana@gmail.com")).thenReturn(true);
        CatalogoController controller = new CatalogoController(mock(CatalogoCodigosPostales.class), servicio);

        var respuesta = controller.disponibilidad(new DisponibilidadRequest("ana@gmail.com", null));

        assertEquals("no-store", respuesta.getHeaders().getCacheControl());
        assertFalse(respuesta.getBody().getDatos().correoDisponible());
    }
}
