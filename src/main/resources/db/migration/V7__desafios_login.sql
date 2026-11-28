-- ===================================================================
-- MIGRACIÓN V7: verificación del correo y autorización de pagos con código
-- ===================================================================
-- Como en una app bancaria:
--  - REGISTRO: al registrarse se envía un código de 6 dígitos al correo; sin correo confirmado no se entrega token.
--  - PAGO: cada cargo se autoriza con un código enviado al correo, ligado al producto y al monto que se autoriza
--    (detalle_hash), o con el de la app autenticadora si el cliente la activó.
-- El código nunca se guarda en claro: solo su HMAC.
CREATE TABLE IF NOT EXISTS desafios_login (
    id                  VARCHAR(36)     PRIMARY KEY,
    usuario_id          BIGINT          NOT NULL,
    usuario_login       VARCHAR(150)    NOT NULL,
    codigo_hash         VARCHAR(64)     NOT NULL,
    metodo              VARCHAR(10)     NOT NULL,
    proposito           VARCHAR(10)     NOT NULL,
    detalle_hash        VARCHAR(64),
    intentos            INTEGER         NOT NULL DEFAULT 0,
    envios              INTEGER         NOT NULL DEFAULT 1,
    usado               BOOLEAN         NOT NULL DEFAULT FALSE,
    expira_en           TIMESTAMP WITH TIME ZONE NOT NULL,
    ultimo_envio        TIMESTAMP WITH TIME ZONE NOT NULL,
    fecha_creacion      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_desafio_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_desafio_usuario ON desafios_login(usuario_id, proposito);

-- Correo confirmado con el código del registro (se vuelve a pedir si el cliente cambia su correo)
ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS correo_verificado BOOLEAN NOT NULL DEFAULT FALSE;

-- Bloqueo temporal del inicio de sesión tras varias contraseñas incorrectas seguidas
ALTER TABLE login ADD COLUMN IF NOT EXISTS intentos_fallidos INTEGER NOT NULL DEFAULT 0;
ALTER TABLE login ADD COLUMN IF NOT EXISTS bloqueado_hasta TIMESTAMP WITH TIME ZONE;
