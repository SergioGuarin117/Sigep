-- Borra los pacientes simulados (y sus consultas) y las alertas generadas por la IA.
--   Bash/CMD:    docker exec -i sigep-postgres psql -U postgres -d sigep_db < backend/db/ejemplos/limpiar-simulacion.sql
--   PowerShell:  Get-Content backend\db\ejemplos\limpiar-simulacion.sql -Raw | docker exec -i sigep-postgres psql -U postgres -d sigep_db
BEGIN;
DELETE FROM pacientes WHERE tipo_documento = 'SIM';
DELETE FROM alertas_epidemiologicas WHERE origen = 'ia';
COMMIT;
