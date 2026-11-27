package com.proyecto.servicios.entity.transaccion;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Verificación de una referencia de pago (consulta a {@code verifyReference.do} o validación de formato).
 *
 * @author Equipo de Desarrollo
 * @version 1.0
 */
@Entity
@Table(name = "verificaciones_referencia")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VerificacionReferenciaEntity {

    /** Identificador que la app envía al pagar para demostrar que la referencia se validó. */
    @Id
    @Column(name = "folio", length = 36)
    private String folio;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "id_servicio", nullable = false)
    private Integer idServicio;

    @Column(name = "id_producto_pago")
    private Long idProductoPago;

    @Column(name = "id_producto_consulta")
    private Long idProductoConsulta;

    @Column(name = "referencia", nullable = false, length = 100)
    private String referencia;

    @Column(name = "valida", nullable = false)
    private boolean valida;

    /** {@code true} si GestoPago la verificó con verifyReference; {@code false} si solo se validó el formato. */
    @Column(name = "consultada_en_linea", nullable = false)
    private boolean consultadaEnLinea;

    /** Saldo pendiente que reporta GestoPago para la referencia (negativo = saldo a favor). */
    @Column(name = "saldo", precision = 15, scale = 2)
    private BigDecimal saldo;

    @Column(name = "codigo_respuesta", length = 4)
    private String codigoRespuesta;

    @Column(name = "mensaje_respuesta", length = 300)
    private String mensajeRespuesta;

    /** Respuesta XML de GestoPago (evidencia del consumo de la API). */
    @Column(name = "respuesta_gestopago", columnDefinition = "TEXT")
    private String respuestaGestoPago;

    @Column(name = "fecha_creacion", nullable = false)
    private OffsetDateTime fechaCreacion;

    @Column(name = "expira_en", nullable = false)
    private OffsetDateTime expiraEn;
}
