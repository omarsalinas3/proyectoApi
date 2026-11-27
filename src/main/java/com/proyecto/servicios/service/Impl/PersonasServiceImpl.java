package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.sf.Personas;
import com.proyecto.servicios.model.EliminaPersonaRequest;
import com.proyecto.servicios.model.GenericResponse;
import com.proyecto.servicios.model.PersonaResponse;
import com.proyecto.servicios.model.PersonasRequest;
import com.proyecto.servicios.repositorys.sf.PersonasRepository;
import com.proyecto.servicios.service.PersonaService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PersonasServiceImpl implements PersonaService {

    private static final String MENSAJE_NO_EXISTE = "La persona no existe ";

    private final PersonasRepository personasRepository;

    @Override
    public PersonaResponse creaPersona(PersonasRequest personasRequest) {
        Personas persona = new Personas();
        persona.setNombre(personasRequest.getNombre());
        persona.setApellidoMaterno(personasRequest.getApellidoMaterno());
        persona.setApellidoP(personasRequest.getApellidoP());
        personasRepository.save(persona);

        PersonaResponse respuesta = new PersonaResponse();
        respuesta.setCodigo(1);
        respuesta.setMensaje("Exito");
        BeanUtils.copyProperties(persona, respuesta);
        return respuesta;
    }

    @Override
    public GenericResponse eliminaPersona(EliminaPersonaRequest eliminaPersonaRequest) {
        GenericResponse respuesta = new GenericResponse();
        Optional<Personas> existePersona = personasRepository.findByNombre(eliminaPersonaRequest.getNombre());
        if (existePersona.isPresent()) {
            personasRepository.delete(existePersona.get());
            respuesta.setCodigo(0);
            respuesta.setMensaje("La persona ha sido eliminada correctamente");
        } else {
            respuesta.setCodigo(1);
            respuesta.setMensaje(MENSAJE_NO_EXISTE);
        }
        return respuesta;
    }

    @Override
    public GenericResponse actualizaPersona(PersonasRequest personasRequest) {
        GenericResponse respuesta = new GenericResponse();
        Optional<Personas> existePersona = personasRepository.findByNombre(personasRequest.getNombre());
        if (existePersona.isPresent()) {
            Personas personaActualiza = existePersona.get();
            personaActualiza.setApellidoP(personasRequest.getApellidoP());
            personaActualiza.setApellidoMaterno(personasRequest.getApellidoMaterno());
            personasRepository.save(personaActualiza);
            respuesta.setCodigo(0);
            respuesta.setMensaje("la persona ha sido actualizada correctamente");
        } else {
            respuesta.setCodigo(1);
            respuesta.setMensaje(MENSAJE_NO_EXISTE);
        }
        return respuesta;
    }
}
