// MODELO: IPS y su capacidad (camas, inventario, personal). No conoce HTTP.
const pool = require("../config/db");

const SELECT_IPS = `
  SELECT i.id, i.nombre, i.nit, i.nivel_atencion, i.direccion,
         ST_Y(i.ubicacion::geometry) AS latitud,
         ST_X(i.ubicacion::geometry) AS longitud,
         i.activo
  FROM ips i`;

const PUNTO = (lon, lat) => `ST_SetSRID(ST_MakePoint($${lon}, $${lat}), 4326)::geography`;

function escaparLike(texto) {
  return texto.replace(/[\\%_]/g, "\\$&");
}

async function listar({ activo, texto }) {
  const condiciones = [];
  const valores = [];
  if (activo !== undefined) {
    valores.push(activo);
    condiciones.push(`i.activo = $${valores.length}`);
  }
  if (texto) {
    valores.push(`%${escaparLike(texto)}%`);
    condiciones.push(`(i.nombre ILIKE $${valores.length} OR i.direccion ILIKE $${valores.length})`);
  }
  const where = condiciones.length ? `WHERE ${condiciones.join(" AND ")}` : "";
  const resultado = await pool.query(`${SELECT_IPS} ${where} ORDER BY i.nombre`, valores);
  return resultado.rows;
}

async function buscarPorId(id) {
  const resultado = await pool.query(`${SELECT_IPS} WHERE i.id = $1`, [id]);
  return resultado.rows[0] || null;
}

// Capacidad de varias IPS en 3 consultas (evita N+1). Devuelve Map id -> {camas, inventario, personal}.
async function capacidadDe(ids) {
  const mapa = new Map(ids.map((id) => [String(id), { camas: [], inventario: [], personal: [] }]));
  if (!ids.length) return mapa;
  const [camas, inventario, personal] = await Promise.all([
    pool.query(
      `SELECT id, ips_id, tipo, total, ocupadas, actualizado_en FROM capacidad_camas
       WHERE ips_id = ANY($1) ORDER BY tipo`,
      [ids]
    ),
    pool.query(
      `SELECT id, ips_id, categoria, nombre, unidad, cantidad, stock_minimo, actualizado_en
       FROM inventario_ips WHERE ips_id = ANY($1) ORDER BY categoria, nombre`,
      [ids]
    ),
    pool.query(
      `SELECT id, ips_id, perfil, total, disponibles, actualizado_en FROM personal_salud
       WHERE ips_id = ANY($1) ORDER BY perfil`,
      [ids]
    ),
  ]);
  camas.rows.forEach((f) => mapa.get(String(f.ips_id)).camas.push(f));
  inventario.rows.forEach((f) => mapa.get(String(f.ips_id)).inventario.push(f));
  personal.rows.forEach((f) => mapa.get(String(f.ips_id)).personal.push(f));
  return mapa;
}

async function crear({ nombre, nit, nivel_atencion, direccion, latitud, longitud }) {
  const tieneUbicacion = latitud != null && longitud != null;
  const base = [nombre, nit ?? null, nivel_atencion ?? null, direccion ?? null];
  const resultado = await pool.query(
    `INSERT INTO ips (nombre, nit, nivel_atencion, direccion, ubicacion)
     VALUES ($1, $2, $3, $4, ${tieneUbicacion ? PUNTO(5, 6) : "NULL"})
     RETURNING id`,
    tieneUbicacion ? [...base, longitud, latitud] : base
  );
  return buscarPorId(resultado.rows[0].id);
}

async function actualizar(id, cambios) {
  const asignaciones = [];
  const valores = [];
  for (const campo of ["nombre", "nit", "nivel_atencion", "direccion", "activo"]) {
    if (campo in cambios) {
      valores.push(cambios[campo]);
      asignaciones.push(`${campo} = $${valores.length}`);
    }
  }
  if ("latitud" in cambios) {
    if (cambios.latitud === null) {
      asignaciones.push("ubicacion = NULL");
    } else {
      valores.push(cambios.longitud, cambios.latitud);
      asignaciones.push(`ubicacion = ${PUNTO(valores.length - 1, valores.length)}`);
    }
  }
  valores.push(id);
  const resultado = await pool.query(
    `UPDATE ips SET ${asignaciones.join(", ")} WHERE id = $${valores.length} RETURNING id`,
    valores
  );
  return resultado.rows[0] ? buscarPorId(id) : null;
}

async function guardarCama(ipsId, { tipo, total, ocupadas }) {
  const r = await pool.query(
    `INSERT INTO capacidad_camas (ips_id, tipo, total, ocupadas) VALUES ($1, $2, $3, $4)
     ON CONFLICT (ips_id, tipo) DO UPDATE SET total = EXCLUDED.total, ocupadas = EXCLUDED.ocupadas
     RETURNING id, tipo, total, ocupadas, actualizado_en`,
    [ipsId, tipo, total, ocupadas]
  );
  return r.rows[0];
}

async function guardarInventario(ipsId, { categoria, nombre, unidad, cantidad, stock_minimo }) {
  const r = await pool.query(
    `INSERT INTO inventario_ips (ips_id, categoria, nombre, unidad, cantidad, stock_minimo)
     VALUES ($1, $2, $3, COALESCE($4, 'unidad'), $5, $6)
     ON CONFLICT (ips_id, categoria, nombre) DO UPDATE SET
       unidad = COALESCE($4, inventario_ips.unidad),
       cantidad = EXCLUDED.cantidad,
       stock_minimo = EXCLUDED.stock_minimo
     RETURNING id, categoria, nombre, unidad, cantidad, stock_minimo, actualizado_en`,
    [ipsId, categoria, nombre, unidad ?? null, cantidad, stock_minimo]
  );
  return r.rows[0];
}

async function guardarPersonal(ipsId, { perfil, total, disponibles }) {
  const r = await pool.query(
    `INSERT INTO personal_salud (ips_id, perfil, total, disponibles) VALUES ($1, $2, $3, $4)
     ON CONFLICT (ips_id, perfil) DO UPDATE SET total = EXCLUDED.total, disponibles = EXCLUDED.disponibles
     RETURNING id, perfil, total, disponibles, actualizado_en`,
    [ipsId, perfil, total, disponibles]
  );
  return r.rows[0];
}

async function eliminarInventario(ipsId, itemId) {
  const r = await pool.query("DELETE FROM inventario_ips WHERE id = $1 AND ips_id = $2", [itemId, ipsId]);
  return r.rowCount > 0;
}

async function eliminarPersonal(ipsId, itemId) {
  const r = await pool.query("DELETE FROM personal_salud WHERE id = $1 AND ips_id = $2", [itemId, ipsId]);
  return r.rowCount > 0;
}

module.exports = {
  listar, buscarPorId, capacidadDe, crear, actualizar,
  guardarCama, guardarInventario, guardarPersonal, eliminarInventario, eliminarPersonal,
};
