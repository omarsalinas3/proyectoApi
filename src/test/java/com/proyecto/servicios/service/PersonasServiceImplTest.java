package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.sf.Personas;
import com.proyecto.servicios.model.EliminaPersonaRequest;
import com.proyecto.servicios.model.GenericResponse;
import com.proyecto.servicios.model.PersonaResponse;
import com.proyecto.servicios.model.PersonasRequest;
import com.proyecto.servicios.repositorys.sf.PersonasRepository;
import com.proyecto.servicios.service.Impl.PersonasServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Pruebas Unitarias - PersonasServiceImpl")
class PersonasServiceImplTest {

    private final PersonasRepository repositorio = mock(PersonasRepository.class);
    private final PersonasServiceImpl servicio = new PersonasServiceImpl(repositorio);

    private static Personas persona(String nombre) {
        Personas p = new Personas();
        p.setId(1);
        p.setNombre(nombre);
        p.setApellidoP("Pérez");
        p.setApellidoMaterno("López");
        return p;
    }

    @Test
    @DisplayName("Crear guarda la persona y devuelve sus datos con código 1")
    void crea() {
        PersonaResponse r = servicio.creaPersona(new PersonasRequest("Ana", "Ruiz", "Soto"));

        ArgumentCaptor<Personas> guardada = ArgumentCaptor.forClass(Personas.class);
        verify(repositorio).save(guardada.capture());
        assertEquals("Ana", guardada.getValue().getNombre());
        assertEquals("Ruiz", guardada.getValue().getApellidoP());
        assertEquals("Soto", guardada.getValue().getApellidoMaterno());
        assertEquals(1, r.getCodigo());
        assertEquals("Exito", r.getMensaje());
        assertEquals("Ana", r.getNombre());
        assertEquals("Ruiz", r.getApellidoP());
        assertEquals("Soto", r.getApellidoMaterno());
    }

    @Test
    @DisplayName("Eliminar: existe → se borra (código 0); no existe → código 1 sin borrar")
    void elimina() {
        Personas ana = persona("Ana");
        when(repositorio.findByNombre("Ana")).thenReturn(Optional.of(ana));
        when(repositorio.findByNombre("Nadie")).thenReturn(Optional.empty());
        EliminaPersonaRequest existe = new EliminaPersonaRequest();
        existe.setNombre("Ana");
        EliminaPersonaRequest noExiste = new EliminaPersonaRequest();
        noExiste.setNombre("Nadie");

        GenericResponse borrada = servicio.eliminaPersona(existe);
        GenericResponse sinPersona = servicio.eliminaPersona(noExiste);

        assertEquals(0, borrada.getCodigo());
        verify(repositorio).delete(ana);
        assertEquals(1, sinPersona.getCodigo());
        assertEquals("La persona no existe ", sinPersona.getMensaje());
        verify(repositorio, times(1)).delete(any());
    }

    @Test
    @DisplayName("Actualizar: existe → cambia apellidos (código 0); no existe → código 1 sin guardar")
    void actualiza() {
        Personas ana = persona("Ana");
        when(repositorio.findByNombre("Ana")).thenReturn(Optional.of(ana));
        when(repositorio.findByNombre("Nadie")).thenReturn(Optional.empty());

        GenericResponse actualizada = servicio.actualizaPersona(new PersonasRequest("Ana", "Gómez", "Vela"));
        GenericResponse sinPersona = servicio.actualizaPersona(new PersonasRequest("Nadie", "X", "Y"));

        assertEquals(0, actualizada.getCodigo());
        assertEquals("Gómez", ana.getApellidoP());
        assertEquals("Vela", ana.getApellidoMaterno());
        verify(repositorio).save(ana);
        assertEquals(1, sinPersona.getCodigo());
        verify(repositorio, times(1)).save(any());
    }
}
