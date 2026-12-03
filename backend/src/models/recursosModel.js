// MODELO: datos para la matriz demanda vs. capacidad y recomendaciones de recursos. No conoce HTTP.
const pool = require("../config/db");

// ---------------------------------------------------------------- insumos de la matriz
// Ultima evaluacion reciente de cada persona alojada (sin cerrar) agrupada por estado clinico y traslado.
async function demandaPorAlbergue(horas) {
  const r = await pool.query(
    `SELECT p.albergue_id, e.estado_clinico::text AS estado_clinico, e.requiere_traslado, COUNT(*)::int AS n
     FROM (
       SELECT DISTINCT ON (paciente_id) paciente_id, estado_clinico, requiere_traslado
       FROM evaluaciones_triage
       WHERE evaluado_en >= NOW() - $1 * INTERVAL '1 hour'
       ORDER BY paciente_id, evaluado_en DESC, id DESC
     ) e
     JOIN pacientes p ON p.id = e.paciente_id
     WHERE NOT p.cerrado AND p.albergue_id IS NOT NULL
     GROUP BY p.albergue_id, e.estado_clinico, e.requiere_traslado`,
    [horas]
  );
  return r.rows;
}

// Albergues activos con su IPS activa mas cercana (PostGIS).
async function alberguesConIps() {
  const r = await pool.query(
    `SELECT a.id, a.nombre,
            ST_Y(a.ubicacion::geometry) AS latitud, ST_X(a.ubicacion::geometry) AS longitud,
            (SELECT COUNT(*)::int FROM pacientes p WHERE p.albergue_id = a.id AND NOT p.cerrado) AS personas_alojadas,
            n.ips_id, n.distancia_m
     FROM albergues a
     LEFT JOIN LATERAL (
       SELECT i.id AS ips_id, ROUND(ST_Distance(a.ubicacion, i.ubicacion))::int AS distancia_m
       FROM ips i
       WHERE i.activo AND i.ubicacion IS NOT NULL AND a.ubicacion IS NOT NULL
       ORDER BY ST_Distance(a.ubicacion, i.ubicacion), i.id
       LIMIT 1
     ) n ON TRUE
     WHERE a.activo
     ORDER BY a.nombre`
  );
  return r.rows;
}

// Coordenadas de las IPS activas (para dibujar el mapa en la app).
async function coordenadasIps() {
  const r = await pool.query(
    `SELECT id, ST_Y(ubicacion::geometry) AS latitud, ST_X(ubicacion::geometry) AS longitud
     FROM ips WHERE activo`
  );
  return r.rows;
}

async function alertasActivasPorAlbergue() {
  const r = await pool.query(
    `SELECT albergue_id, nivel::text AS nivel, COUNT(*)::int AS n
     FROM alertas_epidemiologicas
     WHERE estado <> 'resuelta' AND albergue_id IS NOT NULL
     GROUP BY albergue_id, nivel`
  );
  return r.rows;
}

// Distancias IPS-IPS e IPS-albergue (ambos sentidos se resuelven en el recomendador).
async function distancias() {
  const r = await pool.query(
    `SELECT 'ips' AS origen_tipo, i.id AS origen_id, 'ips' AS destino_tipo, j.id AS destino_id,
            ROUND(ST_Distance(i.ubicacion, j.ubicacion))::int AS metros
     FROM ips i JOIN ips j ON j.id <> i.id
     WHERE i.activo AND j.activo AND i.ubicacion IS NOT NULL AND j.ubicacion IS NOT NULL
     UNION ALL
     SELECT 'ips', i.id, 'albergue', a.id, ROUND(ST_Distance(i.ubicacion, a.ubicacion))::int
     FROM ips i CROSS JOIN albergues a
     WHERE i.activo AND a.activo AND i.ubicacion IS NOT NULL AND a.ubicacion IS NOT NULL`
  );
  return r.rows;
}

// ---------------------------------------------------------------- recomendaciones
const COLUMNAS = `r.id, r.tipo, r.descripcion, r.cantidad,
  r.origen_ips_id, r.origen_albergue_id, r.destino_ips_id, r.destino_albergue_id,
  COALESCE(oi.nombre, oa.nombre) AS origen_nombre, COALESCE(di.nombre, da.nombre) AS destino_nombre,
  r.justificacion, r.estado, r.generada_en, r.decidida_por, r.decidida_en`;
const DESDE = `FROM recomendaciones_recursos r
  LEFT JOIN ips oi ON oi.id = r.origen_ips_id LEFT JOIN albergues oa ON oa.id = r.origen_albergue_id
  LEFT JOIN ips di ON di.id = r.destino_ips_id LEFT JOIN albergues da ON da.id = r.destino_albergue_id`;
const ORDEN = `ORDER BY CASE r.estado WHEN 'sugerida' THEN 0 WHEN 'aprobada' THEN 1 ELSE 2 END, r.generada_en DESC, r.id DESC`;

async function listar({ estado, ipsId }, { limite, desplazamiento }) {
  const condiciones = [];
  const valores = [];
  if (estado) { valores.push(estado); condiciones.push(`r.estado = $${valores.length}`); }
  if (ipsId !== undefined) {
    valores.push(ipsId);
    condiciones.push(`(r.origen_ips_id = $${valores.length} OR r.destino_ips_id = $${valores.length})`);
  }
  const where = condiciones.length ? `WHERE ${condiciones.join(" AND ")}` : "";
  const [filas, total, pendientes] = await Promise.all([
    pool.query(`SELECT ${COLUMNAS} ${DESDE} ${where} ${ORDEN} LIMIT $${valores.length + 1} OFFSET $${valores.length + 2}`,
      [...valores, limite, desplazamiento]),
    pool.query(`SELECT COUNT(*)::int AS total ${DESDE} ${where}`, valores),
    pool.query("SELECT COUNT(*)::int AS n FROM recomendaciones_recursos WHERE estado = 'sugerida'"),
  ]);
  return { filas: filas.rows, total: total.rows[0].total, sugeridas: pendientes.rows[0].n };
}

async function buscarPorId(id) {
  const r = await pool.query(`SELECT ${COLUMNAS} ${DESDE} WHERE r.id = $1`, [id]);
  return r.rows[0] || null;
}

// Aprobadas que aun no se ejecutan: ya estan "comprometidas" y no se vuelven a recomendar.
async function aprobadas() {
  const r = await pool.query(
    `SELECT tipo::text AS tipo, descripcion, cantidad, origen_ips_id, origen_albergue_id, destino_ips_id, destino_albergue_id
     FROM recomendaciones_recursos WHERE estado = 'aprobada'`
  );
  return r.rows;
}

/** Reemplaza las recomendaciones "sugeridas" por las nuevas (las ya decididas no se tocan). */
async function reemplazarSugeridas(items) {
  const cliente = await pool.connect();
  try {
    await cliente.query("BEGIN");
    const borradas = await cliente.query("DELETE FROM recomendaciones_recursos WHERE estado = 'sugerida' RETURNING id");
    const ids = [];
    for (const it of items) {
      const r = await cliente.query(
        `INSERT INTO recomendaciones_recursos
           (tipo, descripcion, cantidad, origen_ips_id, origen_albergue_id, destino_ips_id, destino_albergue_id, justificacion)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8) RETURNING id`,
        [it.tipo, it.descripcion, it.cantidad, it.origen_ips_id, it.origen_albergue_id,
          it.destino_ips_id, it.destino_albergue_id, it.justificacion]
      );
      ids.push(r.rows[0].id);
    }
    await cliente.query("COMMIT");
    return { ids, reemplazadas: borradas.rowCount };
  } catch (error) {
    await cliente.query("ROLLBACK").catch(() => {});
    throw error;
  } finally {
    cliente.release();
  }
}

/** Cambia el estado solo si sigue en uno de los estados previos permitidos. Devuelve null si ya cambio. */
async function decidir(id, previos, nuevo, usuarioId) {
  const r = await pool.query(
    `UPDATE recomendaciones_recursos
     SET estado = $1, decidida_por = $2, decidida_en = NOW()
     WHERE id = $3 AND estado = ANY($4::estado_recomendacion[])
     RETURNING id`,
    [nuevo, usuarioId, id, previos]
  );
  return r.rowCount ? buscarPorId(id) : null;
}

module.exports = {
  demandaPorAlbergue, alberguesConIps, coordenadasIps, alertasActivasPorAlbergue, distancias,
  listar, buscarPorId, aprobadas, reemplazarSugeridas, decidir,
};
