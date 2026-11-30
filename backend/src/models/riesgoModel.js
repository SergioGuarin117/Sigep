// MODELO: factores de riesgo sanitario de albergues (historial de registros).
const pool = require("../config/db");

const COLUMNAS = `f.id, f.albergue_id, f.calidad_agua, f.hacinamiento, f.manejo_desechos,
  f.personas_alojadas, f.observaciones, f.registrado_por, f.registrado_en,
  (u.nombre || ' ' || u.apellido) AS registrado_por_nombre`;

async function registrar(albergueId, d, usuarioId) {
  const r = await pool.query(
    `INSERT INTO factores_riesgo_albergue
       (albergue_id, calidad_agua, hacinamiento, manejo_desechos, personas_alojadas, observaciones, registrado_por)
     VALUES ($1, $2, $3, $4, $5, $6, $7) RETURNING id`,
    [albergueId, d.calidad_agua, d.hacinamiento, d.manejo_desechos,
     d.personas_alojadas ?? null, d.observaciones ?? null, usuarioId]
  );
  return buscarPorId(r.rows[0].id);
}

async function buscarPorId(id) {
  const r = await pool.query(
    `SELECT ${COLUMNAS} FROM factores_riesgo_albergue f
     LEFT JOIN usuarios u ON u.id = f.registrado_por WHERE f.id = $1`,
    [id]
  );
  return r.rows[0] || null;
}

async function historial(albergueId, { limite, desplazamiento }) {
  const [filas, total] = await Promise.all([
    pool.query(
      `SELECT ${COLUMNAS} FROM factores_riesgo_albergue f
       LEFT JOIN usuarios u ON u.id = f.registrado_por
       WHERE f.albergue_id = $1 ORDER BY f.registrado_en DESC, f.id DESC LIMIT $2 OFFSET $3`,
      [albergueId, limite, desplazamiento]
    ),
    pool.query("SELECT COUNT(*) FROM factores_riesgo_albergue WHERE albergue_id = $1", [albergueId]),
  ]);
  return { registros: filas.rows, total: Number(total.rows[0].count) };
}

async function ultimo(albergueId) {
  const r = await pool.query(
    `SELECT ${COLUMNAS} FROM factores_riesgo_albergue f
     LEFT JOIN usuarios u ON u.id = f.registrado_por
     WHERE f.albergue_id = $1 ORDER BY f.registrado_en DESC, f.id DESC LIMIT 1`,
    [albergueId]
  );
  return r.rows[0] || null;
}

// Ultimo registro de cada albergue activo (con su capacidad y ocupacion).
async function ultimosDeActivos() {
  const r = await pool.query(
    `SELECT a.id AS albergue_id, a.nombre, a.capacidad_personas,
            (SELECT COUNT(*) FROM pacientes p WHERE p.albergue_id = a.id AND NOT p.cerrado) AS personas_alojadas,
            f.id, f.calidad_agua, f.hacinamiento, f.manejo_desechos, f.observaciones, f.registrado_en
     FROM albergues a
     LEFT JOIN LATERAL (
       SELECT * FROM factores_riesgo_albergue x WHERE x.albergue_id = a.id
       ORDER BY x.registrado_en DESC, x.id DESC LIMIT 1
     ) f ON TRUE
     WHERE a.activo ORDER BY a.nombre`
  );
  return r.rows;
}

module.exports = { registrar, historial, ultimo, ultimosDeActivos };
