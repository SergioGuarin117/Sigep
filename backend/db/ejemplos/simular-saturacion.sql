-- SIMULACION (no se carga sola): personas alojadas que necesitan cama hospitalaria y una IPS casi llena,
-- para ver la matriz demanda vs. capacidad y las recomendaciones de recursos.
--   Bash/CMD:    docker exec -i sigep-postgres psql -U postgres -d sigep_db < backend/db/ejemplos/simular-saturacion.sql
--   PowerShell:  Get-Content backend\db\ejemplos\simular-saturacion.sql -Raw | docker exec -i sigep-postgres psql -U postgres -d sigep_db
--   Luego, como coordinador, en la API: GET /api/matriz y POST /api/recomendaciones/generar.
-- Crea 9 personas con evaluacion reciente: 3 criticas (UCI), 2 graves (urgencias) y 4 con traslado (cama general),
-- repartidas entre El Pinar y La Rivera, y deja el Centro de Salud Norte con 13 de 15 camas generales ocupadas.
-- Para deshacerlo: backend/db/ejemplos/limpiar-saturacion.sql
BEGIN;

CREATE TEMP TABLE sim_demanda ON COMMIT DROP AS
SELECT row_number() OVER () AS n, albergue, estado::estado_clinico AS estado, traslado
FROM (VALUES
  ('El Pinar',   'critico',     true),  ('El Pinar',   'critico',     true),  ('La Rivera',  'critico',     true),
  ('El Pinar',   'grave',       true),  ('La Rivera',  'grave',       true),
  ('El Pinar',   'observacion', true),  ('El Pinar',   'observacion', true),
  ('La Rivera',  'observacion', true),  ('La Rivera',  'estable',     true)
) AS v (albergue, estado, traslado);

INSERT INTO pacientes (tipo_documento, numero_documento, nombres, apellidos, albergue_id)
SELECT 'SIMS', 'SIMS-' || lpad(s.n::text, 3, '0'), 'Paciente ' || s.n, 'Saturacion', a.id
FROM sim_demanda s JOIN albergues a ON a.nombre = s.albergue;

INSERT INTO evaluaciones_triage (paciente_id, albergue_id, evaluado_en, estado_clinico, requiere_traslado, nivel_final)
SELECT p.id, p.albergue_id, NOW() - make_interval(hours => (2 + s.n)::int), s.estado, s.traslado,
       CASE s.estado WHEN 'critico' THEN 'rojo' WHEN 'grave' THEN 'rojo' ELSE 'amarillo' END::nivel_triage
FROM sim_demanda s
JOIN pacientes p ON p.tipo_documento = 'SIMS' AND p.numero_documento = 'SIMS-' || lpad(s.n::text, 3, '0');

-- Centro de Salud Norte casi lleno (en los datos de ejemplo tiene 5 de 15 ocupadas).
UPDATE capacidad_camas SET ocupadas = 13
WHERE tipo = 'general' AND ips_id = (SELECT id FROM ips WHERE nombre = 'Centro de Salud Norte');

COMMIT;
