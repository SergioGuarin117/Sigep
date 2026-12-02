-- Deshace simular-saturacion.sql: borra las personas simuladas, devuelve las camas del Centro de Salud Norte
-- a su valor de ejemplo (5 de 15) y descarta las recomendaciones que quedaron sugeridas.
--   Bash/CMD:    docker exec -i sigep-postgres psql -U postgres -d sigep_db < backend/db/ejemplos/limpiar-saturacion.sql
--   PowerShell:  Get-Content backend\db\ejemplos\limpiar-saturacion.sql -Raw | docker exec -i sigep-postgres psql -U postgres -d sigep_db
BEGIN;
DELETE FROM pacientes WHERE tipo_documento = 'SIMS';
UPDATE capacidad_camas SET ocupadas = 5
WHERE tipo = 'general' AND ips_id = (SELECT id FROM ips WHERE nombre = 'Centro de Salud Norte');
DELETE FROM recomendaciones_recursos WHERE estado = 'sugerida';
COMMIT;
