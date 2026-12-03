-- Sincronizacion diferida (app Android sin conexion).
-- La app guarda lo que registra sin internet y lo envia despues. Cada envio lleva una clave unica
-- (cabecera Idempotency-Key): si la respuesta se pierde y la app reintenta, el servidor reconoce la clave
-- y devuelve el registro ya creado en vez de duplicarlo.
--
-- Es idempotente: se puede ejecutar sobre una base que ya existe, sin borrar datos:
--   docker exec -i sigep-postgres psql -U postgres -d sigep_db < backend/db/init/09-sincronizacion.sql

ALTER TABLE pacientes ADD COLUMN IF NOT EXISTS clave_cliente UUID;
CREATE UNIQUE INDEX IF NOT EXISTS ux_pacientes_clave_cliente
    ON pacientes (registrado_por, clave_cliente) WHERE clave_cliente IS NOT NULL;

ALTER TABLE evaluaciones_triage ADD COLUMN IF NOT EXISTS clave_cliente UUID;
CREATE UNIQUE INDEX IF NOT EXISTS ux_evaluaciones_clave_cliente
    ON evaluaciones_triage (evaluado_por, clave_cliente) WHERE clave_cliente IS NOT NULL;
