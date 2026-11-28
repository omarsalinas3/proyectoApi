package com.proyecto.servicios.entity.cliente;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Segundo paso pendiente de un inicio de sesión: el código enviado al correo (solo su HMAC) y sus límites de uso.
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Entity
@Table(name = "desafios_login")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DesafioLoginEntity {

    /** Identificador que la app envía junto con el código para completar el inicio de sesión. */
    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    /** Identificador con el que el cliente inició sesión (usuario, correo o CURP); va en el token. */
    @Column(name = "usuario_login", nullable = false, length = 150)
    private String usuarioLogin;

    @Column(name = "codigo_hash", nullable = false, length = 64)
    private String codigoHash;

    /** CORREO o TOTP (cliente sin correo registrado que usa su app autenticadora). */
    @Column(name = "metodo", nullable = false, length = 10)
    private String metodo;

    /** REGISTRO (confirmar el correo) o PAGO (autorizar un cargo). */
    @Column(name = "proposito", nullable = false, length = 10)
    private String proposito;

    /** En pagos: HMAC del cliente, producto y monto autorizados; el código no sirve para otro cargo. */
    @Column(name = "detalle_hash", length = 64)
    private String detalleHash;

    @Column(name = "intentos", nullable = false)
    private int intentos;

    @Column(name = "envios", nullable = false)
    private int envios;

    @Column(name = "usado", nullable = false)
    private boolean usado;

    @Column(name = "expira_en", nullable = false)
    private OffsetDateTime expiraEn;

    @Column(name = "ultimo_envio", nullable = false)
    private OffsetDateTime ultimoEnvio;

    @Column(name = "fecha_creacion", nullable = false)
    private OffsetDateTime fechaCreacion;
}
