package com.proyecto.servicios.repositorys.cliente;

import com.proyecto.servicios.entity.cliente.DesafioLoginEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Códigos de verificación pendientes (inicio de sesión, confirmación de correo y autorización de pagos).
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Repository
public interface DesafioLoginRepository extends JpaRepository<DesafioLoginEntity, String> {

    /** Último código sin usar del cliente para un propósito (para no reenviar uno nuevo en cada intento). */
    Optional<DesafioLoginEntity> findFirstByUsuarioIdAndPropositoAndUsadoFalseOrderByFechaCreacionDesc(Long usuarioId,
                                                                                                    String proposito);
}
