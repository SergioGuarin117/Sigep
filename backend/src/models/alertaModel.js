// MODELO: alertas epidemiologicas y consultas que alimentan la deteccion de brotes (PostGIS).
const pool = require("../config/db");

const COLUMNAS = `a.id, a.albergue_id, al.nombre AS albergue, a.sindrome, a.nivel, a.estado, a.titulo,
  a.casos_detectados, a.ventana_inicio, a.ventana_fin, a.riesgo_ia, a.origen, a.detalle,
  a.creada_por, a.creada_en, a.actualizado_en`;
const DESDE = "FROM alertas_epidemiologicas a LEFT JOIN albergues al ON al.id = a.albergue_id";
const ORDEN = `ORDER BY (a.estado = 'resuelta'),
  CASE a.nivel WHEN 'critica' THEN 0 WHEN 'alta' THEN 1 ELSE 2 END, a.creada_en DESC, a.id DESC`;

// ---------------------------------------------------------------- consulta
async function listar({ estado, nivel, sindrome, origen, albergueId, activas }, { limite, desplazamiento }) {
  const condiciones = [];
  const valores = [];
  const agregar = (sql, valor) => { valores.push(valor); condiciones.push(sql.replace("?", `$${valores.length}`)); };
  if (estado) agregar("a.estado = ?", estado);
  if (nivel) agregar("a.nivel = ?", nivel);
  if (sindrome) agregar("a.sindrome = ?", sindrome);
  if (origen) agregar("a.origen = ?", origen);
  if (albergueId) agregar("a.albergue_id = ?", albergueId);
  if (activas === true) condiciones.push("a.estado <> 'resuelta'");
  if (activas === false) condiciones.push("a.estado = 'resuelta'");
  const where = condiciones.length ? `WHERE ${condiciones.join(" AND ")}` : "";
  const [filas, total] = await Promise.all([
    pool.query(`SELECT ${COLUMNAS} ${DESDE} ${where} ${ORDEN} LIMIT $${valores.length + 1} OFFSET $${valores.length + 2}`,
      [...valores, limite, desplazamiento]),
    pool.query(`SELECT COUNT(*)::int AS total ${DESDE} ${where}`, valores),
  ]);
  return { filas: filas.rows, total: total.rows[0].total };
}

// Alertas sin resolver por nivel (para insignias y el resumen de Inicio).
async function conteoActivas() {
  const r = await pool.query(
    "SELECT nivel::text AS nivel, COUNT(*)::int AS n FROM alertas_epidemiologicas WHERE estado <> 'resuelta' GROUP BY nivel"
  );
  const conteo = { critica: 0, alta: 0, moderada: 0 };
  r.rows.forEach((f) => { conteo[f.nivel] = f.n; });
  return conteo;
}

async function buscarPorId(id) {
  const r = await pool.query(`SELECT ${COLUMNAS} ${DESDE} WHERE a.id = $1`, [id]);
  return r.rows[0] || null;
}

// ---------------------------------------------------------------- escritura manual
async function crearManual(d, usuarioId) {
  const detalle = d.descripcion ? { descripcion: d.descripcion } : null;
  const r = await pool.query(
    `INSERT INTO alertas_epidemiologicas (albergue_id, sindrome, nivel, titulo, casos_detectados, origen, detalle, creada_por)
     VALUES ($1, $2, $3, $4, $5, 'manual', $6, $7) RETURNING id`,
    [d.albergue_id ?? null, d.sindrome, d.nivel, d.titulo, d.casos_detectados ?? 0, detalle, usuarioId]
  );
  return buscarPorId(r.rows[0].id);
}

// Cambia el estado y deja constancia (quien, cuando, nota) en detalle.historial.
async function cambiarEstado(id, estado, usuarioId, nota) {
  const r = await pool.query(
    `UPDATE alertas_epidemiologicas a SET estado = $2::estado_alerta,
       detalle = jsonb_set(COALESCE(a.detalle, '{}'::jsonb), '{historial}',
         COALESCE(a.detalle->'historial', '[]'::jsonb) || jsonb_build_array(jsonb_strip_nulls(jsonb_build_object(
           'estado', $5::text, 'anterior', prev.estado::text, 'por', $3::bigint, 'en', NOW(), 'nota', $4::text))))
     FROM (SELECT id, estado FROM alertas_epidemiologicas WHERE id = $1) prev
     WHERE a.id = prev.id RETURNING a.id`,
    [id, estado, usuarioId, nota ?? null, estado]
  );
  return r.rows[0] ? buscarPorId(id) : null;
}

// ---------------------------------------------------------------- insumos de la deteccion
async function alberguesActivos() {
  const r = await pool.query(
    `SELECT a.id, a.nombre,
            (SELECT COUNT(*)::int FROM pacientes p WHERE p.albergue_id = a.id AND NOT p.cerrado) AS poblacion
     FROM albergues a WHERE a.activo ORDER BY a.id`
  );
  return r.rows;
}

// Casos NUEVOS: la primera consulta de cada paciente por sindrome (un paciente que vuelve no es otro caso).
async function casosPorDia(dias, zona) {
  const r = await pool.query(
    `SELECT albergue_id, sindrome::text AS sindrome, hace_dias, COUNT(*)::int AS casos
     FROM (
       SELECT p.albergue_id, p.sindrome,
              ((NOW() AT TIME ZONE $1)::date - (p.evaluado_en AT TIME ZONE $1)::date) AS hace_dias
       FROM (
         SELECT DISTINCT ON (e.paciente_id, e.sindrome) e.albergue_id, e.sindrome, e.evaluado_en
         FROM evaluaciones_triage e
         WHERE e.albergue_id IS NOT NULL AND e.sindrome IN ('febril', 'gastrointestinal', 'respiratorio')
         ORDER BY e.paciente_id, e.sindrome, e.evaluado_en
       ) p
     ) c
     WHERE hace_dias >= 0 AND hace_dias < $2
     GROUP BY albergue_id, sindrome, hace_dias`,
    [zona, dias]
  );
  return r.rows;
}

// PostGIS: pares de albergues activos a menos de `radioM` metros.
async function vecinos(radioM) {
  const r = await pool.query(
    `SELECT a.id AS albergue_id, b.id AS vecino_id, ROUND(ST_Distance(a.ubicacion, b.ubicacion))::int AS distancia_m
     FROM albergues a JOIN albergues b ON b.id <> a.id AND ST_DWithin(a.ubicacion, b.ubicacion, $1)
     WHERE a.activo AND b.activo AND a.ubicacion IS NOT NULL AND b.ubicacion IS NOT NULL`,
    [radioM]
  );
  return r.rows;
}

/**
 * Crea o actualiza la alerta de IA de un albergue y sindrome.
 * - Si hay una alerta de IA sin resolver, la actualiza (conserva estado e historial).
 * - Si la ultima se resolvio hace menos de 24 h y no hay mas casos, no la reabre ("omitida").
 * Devuelve { accion: "creada" | "actualizada" | "omitida", id }.
 */
async function guardarAlertaIA(b, { titulo, dias, zona, detalle }) {
  const abierta = await pool.query(
    `SELECT id FROM alertas_epidemiologicas
     WHERE albergue_id = $1 AND sindrome = $2 AND origen = 'ia' AND estado <> 'resuelta' ORDER BY id DESC LIMIT 1`,
    [b.albergue_id, b.sindrome]
  );
  const ventana = `(((NOW() AT TIME ZONE $1)::date - ($2::int - 1))::timestamp AT TIME ZONE $1)`;
  if (abierta.rows[0]) {
    await pool.query(
      `UPDATE alertas_epidemiologicas SET nivel = $3, titulo = $4, casos_detectados = $5, riesgo_ia = $6,
         ventana_inicio = ${ventana}, ventana_fin = NOW(),
         detalle = $7::jsonb || jsonb_build_object('historial', COALESCE(detalle->'historial', '[]'::jsonb))
       WHERE id = $8`,
      [zona, dias, b.nivel, titulo, b.casos_ventana, b.riesgo, JSON.stringify(detalle), abierta.rows[0].id]
    );
    return { accion: "actualizada", id: abierta.rows[0].id };
  }
  const resuelta = await pool.query(
    `SELECT 1 FROM alertas_epidemiologicas
     WHERE albergue_id = $1 AND sindrome = $2 AND origen = 'ia' AND estado = 'resuelta'
       AND actualizado_en > NOW() - INTERVAL '24 hours' AND casos_detectados >= $3 LIMIT 1`,
    [b.albergue_id, b.sindrome, b.casos_ventana]
  );
  if (resuelta.rows[0]) return { accion: "omitida", id: null };
  const r = await pool.query(
    `INSERT INTO alertas_epidemiologicas
       (albergue_id, sindrome, nivel, titulo, casos_detectados, ventana_inicio, ventana_fin, riesgo_ia, origen, detalle)
     VALUES ($3, $4, $5, $6, $7, ${ventana}, NOW(), $8, 'ia', $9::jsonb) RETURNING id`,
    [zona, dias, b.albergue_id, b.sindrome, b.nivel, titulo, b.casos_ventana, b.riesgo, JSON.stringify(detalle)]
  );
  return { accion: "creada", id: r.rows[0].id };
}

module.exports = {
  listar, conteoActivas, buscarPorId, crearManual, cambiarEstado,
  alberguesActivos, casosPorDia, vecinos, guardarAlertaIA,
};
