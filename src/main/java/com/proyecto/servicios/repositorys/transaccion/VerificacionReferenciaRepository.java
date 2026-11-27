package com.proyecto.servicios.repositorys.transaccion;

import com.proyecto.servicios.entity.transaccion.VerificacionReferenciaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repositorio de verificaciones de referencia.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Repository
public interface VerificacionReferenciaRepository extends JpaRepository<VerificacionReferenciaEntity, String> {

    Optional<VerificacionReferenciaEntity> findByFolioAndUsuarioId(String folio, Long usuarioId);
}
