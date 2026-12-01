-- SIMULACION (no se carga sola): crea pacientes y consultas de ejemplo para ver la deteccion de brotes.
--   Bash/CMD:    docker exec -i sigep-postgres psql -U postgres -d sigep_db < backend/db/ejemplos/simular-brote.sql
--   PowerShell:  Get-Content backend\db\ejemplos\simular-brote.sql -Raw | docker exec -i sigep-postgres psql -U postgres -d sigep_db
--   Luego, como coordinador, en la API: POST /api/alertas/detectar (o espera a la tarea periodica).
-- Resultado esperado: brote gastrointestinal en El Pinar y casos en La Rivera y Las Flores (agrupacion espacial).
-- Para borrar todo lo simulado: backend/db/ejemplos/limpiar-simulacion.sql
BEGIN;

CREATE TEMP TABLE sim_casos ON COMMIT DROP AS
SELECT row_number() OVER () AS n, albergue, sindrome::sindrome AS sindrome, hace_horas
FROM (
  -- Linea base de El Pinar: un caso gastrointestinal cada ~3 dias en las dos semanas previas.
  SELECT 'El Pinar', 'gastrointestinal', h FROM generate_series(100, 460, 72) AS h
  UNION ALL
  -- Ultimas 40 horas: 7 casos gastrointestinales nuevos en El Pinar.
  SELECT 'El Pinar', 'gastrointestinal', h FROM unnest(ARRAY[2, 6, 11, 18, 25, 31, 38]) AS h
  UNION ALL
  -- Vecinos: La Rivera y Las Flores (1 caso antiguo cada uno y 3 recientes).
  SELECT 'La Rivera', 'gastrointestinal', h FROM unnest(ARRAY[250, 5, 20, 33]) AS h
  UNION ALL
  SELECT 'Las Flores', 'gastrointestinal', h FROM unnest(ARRAY[300, 8, 22, 36]) AS h
  UNION ALL
  -- Ruido normal: un caso respiratorio y uno febril aislados (no deben generar alerta).
  SELECT 'El Puente', 'respiratorio', 10
  UNION ALL
  SELECT 'El Puente', 'febril', 15
) AS v (albergue, sindrome, hace_horas);

-- Poblacion de fondo (personas alojadas sin consulta) para que la tasa de ataque sea realista.
INSERT INTO pacientes (tipo_documento, numero_documento, nombres, apellidos, albergue_id)
SELECT 'SIM', 'SIM-B-' || a.id || '-' || g, 'Alojado ' || g, 'Simulado', a.id
FROM albergues a, generate_series(1, 60) g
WHERE a.nombre IN ('El Pinar', 'La Rivera', 'Las Flores', 'El Puente');

INSERT INTO pacientes (tipo_documento, numero_documento, nombres, apellidos, albergue_id)
SELECT 'SIM', 'SIM-C-' || lpad(s.n::text, 3, '0'), 'Caso ' || s.n, 'Simulado', a.id
FROM sim_casos s JOIN albergues a ON a.nombre = s.albergue;

INSERT INTO evaluaciones_triage (paciente_id, albergue_id, evaluado_en, sindrome, sintomas, nivel_final)
SELECT p.id, p.albergue_id, NOW() - make_interval(hours => s.hace_horas), s.sindrome,
       CASE s.sindrome WHEN 'gastrointestinal' THEN ARRAY['Diarrea', 'Vómito']
                       WHEN 'respiratorio' THEN ARRAY['Tos'] ELSE ARRAY['Fiebre'] END,
       'verde'
FROM sim_casos s
JOIN pacientes p ON p.tipo_documento = 'SIM' AND p.numero_documento = 'SIM-C-' || lpad(s.n::text, 3, '0');

COMMIT;
