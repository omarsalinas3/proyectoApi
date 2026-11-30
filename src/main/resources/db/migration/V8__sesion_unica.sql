-- Sesión única por cliente: identificador de la sesión vigente (el «jti» del token JWT emitido en el último inicio
-- de sesión). Un token de una sesión anterior (otro dispositivo) deja de ser aceptado.
ALTER TABLE login ADD COLUMN IF NOT EXISTS sesion_id VARCHAR(36);
