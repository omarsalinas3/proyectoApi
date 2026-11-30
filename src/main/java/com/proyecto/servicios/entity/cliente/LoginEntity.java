package com.proyecto.servicios.entity.cliente;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Entidad JPA que gestiona las credenciales de acceso, biometría de alta precisión
 * y control de sesión activa/inactiva (tabla {@code login}).
 *
 * <p><strong>Reglas de seguridad y diseño:</strong>
 * <ul>
 *   <li>Username, password y datos biométricos se persisten cifrados.</li>
 *   <li>Mapeo de datos biométricos a nivel de Java mediante {@link BigDecimal} para máxima exactitud numérica.</li>
 *   <li>Control de sesión mediante bandera booleana {@code sesionActiva} y contador de inactividad (default 300 segundos).</li>
 * </ul>
 * </p>
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Entity
@Table(name = "login")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false, unique = true)
    private UsuarioEntity usuario;

    @Column(name = "username_cifrado", nullable = false, unique = true, columnDefinition = "TEXT")
    private String usernameCifrado;

    /**
     * HMAC del usuario: es lo que se usa para buscar y lo que garantiza que no se repita, porque el texto cifrado
     * cambia cada vez que se cifra.
     */
    @Column(name = "username_hash", unique = true, length = 64)
    private String usernameHash;

    @Column(name = "password_hash", nullable = false, columnDefinition = "TEXT")
    private String passwordHash;

    /**
     * Mapeo de datos biométricos de alta precisión usando BigDecimal en Java.
     */
    @Column(name = "datos_biometricos_precision")
    private BigDecimal datosBiometricosPrecision;

    /**
     * Datos biométricos serializados y cifrados para almacenamiento seguro.
     */
    @Column(name = "datos_biometricos_cifrados", columnDefinition = "TEXT")
    private String datosBiometricosCifrados;

    @Column(name = "sesion_activa", nullable = false)
    @Builder.Default
    private Boolean sesionActiva = false;

    @Column(name = "tiempo_inactividad_segundos", nullable = false)
    @Builder.Default
    private Integer tiempoInactividadSegundos = 300;

    @Column(name = "ultima_actividad")
    private OffsetDateTime ultimaActividad;

    @CreationTimestamp
    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private OffsetDateTime fechaCreacion;

    /**
     * Secreto TOTP (RFC 6238) del segundo factor, cifrado con AES. Nulo mientras no se active el 2FA.
     */
    @Column(name = "totp_secreto_cifrado", length = 255)
    private String totpSecretoCifrado;

    /**
     * Indica si el cliente ya confirmó su aplicación de autenticación (requisito para operar transacciones).
     */
    @Column(name = "totp_activo", nullable = false)
    @Builder.Default
    private Boolean totpActivo = false;

    /**
     * Último intervalo TOTP de 30 s aceptado; impide reutilizar el mismo código.
     */
    @Column(name = "totp_ultimo_paso")
    private Long totpUltimoPaso;

    /** Contraseñas incorrectas seguidas; al llegar al máximo se bloquea el acceso un tiempo. */
    @Column(name = "intentos_fallidos", nullable = false)
    @Builder.Default
    private Integer intentosFallidos = 0;

    /** Hasta cuándo está bloqueado el inicio de sesión por intentos fallidos ({@code null} = sin bloqueo). */
    @Column(name = "bloqueado_hasta")
    private OffsetDateTime bloqueadoHasta;

    /**
     * Sesión vigente (el identificador del último token emitido). Al iniciar sesión en otro dispositivo cambia y el
     * token anterior deja de ser aceptado: un cliente solo tiene una sesión abierta a la vez.
     */
    @Column(name = "sesion_id", length = 36)
    private String sesionId;
}
