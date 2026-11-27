-- ===================================================================
-- MIGRACIÓN V6: verificación de referencias antes de pagar un servicio
-- ===================================================================
-- Cada consulta a verifyReference.do (o validación de formato cuando el servicio no ofrece consulta en línea) queda
-- registrada. El pago de un servicio exige el folio de una verificación válida, del mismo cliente, servicio y
-- referencia, y vigente: así no se puede pagar una referencia que no se validó.
CREATE TABLE IF NOT EXISTS verificaciones_referencia (
    folio                   VARCHAR(36)     PRIMARY KEY,
    usuario_id              BIGINT          NOT NULL,
    id_servicio             INTEGER         NOT NULL,
    id_producto_pago        BIGINT,
    id_producto_consulta    BIGINT,
    referencia              VARCHAR(100)    NOT NULL,
    valida                  BOOLEAN         NOT NULL,
    consultada_en_linea     BOOLEAN         NOT NULL,
    saldo                   NUMERIC(15, 2),
    codigo_respuesta        VARCHAR(4),
    mensaje_respuesta       VARCHAR(300),
    respuesta_gestopago     TEXT,
    fecha_creacion          TIMESTAMP WITH TIME ZONE NOT NULL,
    expira_en               TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_verificacion_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_verificacion_usuario ON verificaciones_referencia(usuario_id);
CREATE INDEX IF NOT EXISTS idx_transacciones_usuario_fecha ON transacciones(usuario_id, fecha_creacion DESC);
