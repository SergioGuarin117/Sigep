// MODELO: consultas sobre la bitacora de acceso a datos de salud (auditoria_accesos).
// La tabla es de solo agregado (ver db/init/10-auditoria.sql): aqui no hay UPDATE ni DELETE.
const pool = require("../config/db");

const ACCIONES = Object.freeze(["consulta", "creacion", "edicion", "exportacion"]);

async function registrar({ usuarioId, accion, entidad, entidadId = null, ip = null }) {
  await pool.query(
    `INSERT INTO auditoria_accesos (usuario_id, accion, entidad, entidad_id, ip)
     VALUES ($1, $2, $3, $4, $5)`,
    [usuarioId, accion, entidad, entidadId, ip]
  );
}

const COLUMNAS = `a.id, a.usuario_id, u.nombre || ' ' || u.apellido AS usuario, u.correo, u.rol,
  a.accion, a.entidad, a.entidad_id, a.ip, a.ocurrido_en`;

// filtros: usuarioId, accion, entidad, entidadId, desde, hasta (fechas AAAA-MM-DD, en la zona horaria dada).
async function listar({ usuarioId, accion, entidad, entidadId, desde, hasta, limite, desplazamiento }, zona) {
  const valores = [];
  const condiciones = [];
  const agregar = (sql, valor) => {
    valores.push(valor);
    condiciones.push(sql.replace("?", `$${valores.length}`));
  };
  if (usuarioId !== undefined) agregar("a.usuario_id = ?", usuarioId);
  if (accion !== undefined) agregar("a.accion = ?", accion);
  if (entidad !== undefined) agregar("a.entidad = ?", entidad);
  if (entidadId !== undefined) agregar("a.entidad_id = ?", entidadId);
  if (desde !== undefined) {
    valores.push(zona);
    agregar(`a.ocurrido_en >= (?::date)::timestamp AT TIME ZONE $${valores.length}`, desde);
  }
  if (hasta !== undefined) {
    valores.push(zona);
    agregar(`a.ocurrido_en < ((?::date) + 1)::timestamp AT TIME ZONE $${valores.length}`, hasta);
  }
  const donde = condiciones.length ? `WHERE ${condiciones.join(" AND ")}` : "";
  const [filas, total] = await Promise.all([
    pool.query(
      `SELECT ${COLUMNAS} FROM auditoria_accesos a LEFT JOIN usuarios u ON u.id = a.usuario_id
       ${donde} ORDER BY a.ocurrido_en DESC, a.id DESC
       LIMIT $${valores.length + 1} OFFSET $${valores.length + 2}`,
      [...valores, limite, desplazamiento]
    ),
    pool.query(`SELECT COUNT(*) AS total FROM auditoria_accesos a ${donde}`, valores),
  ]);
  return { total: total.rows[0].total, filas: filas.rows };
}

// Accesos por usuario en los ultimos N dias: sirve para detectar consultas masivas.
async function resumenPorUsuario(dias) {
  const r = await pool.query(
    `SELECT a.usuario_id, u.nombre || ' ' || u.apellido AS usuario, u.rol,
            COUNT(*) AS accesos,
            COUNT(*) FILTER (WHERE a.accion = 'consulta') AS consultas,
            COUNT(*) FILTER (WHERE a.accion = 'creacion') AS creaciones,
            COUNT(*) FILTER (WHERE a.accion = 'edicion') AS ediciones,
            COUNT(*) FILTER (WHERE a.accion = 'exportacion') AS exportaciones,
            COUNT(DISTINCT a.entidad_id) FILTER (WHERE a.entidad = 'pacientes') AS pacientes_distintos,
            MAX(a.ocurrido_en) AS ultimo_acceso
     FROM auditoria_accesos a LEFT JOIN usuarios u ON u.id = a.usuario_id
     WHERE a.ocurrido_en >= NOW() - ($1::int * INTERVAL '1 day')
     GROUP BY a.usuario_id, u.nombre, u.apellido, u.rol
     ORDER BY accesos DESC, a.usuario_id`,
    [dias]
  );
  return r.rows;
}

module.exports = { ACCIONES, registrar, listar, resumenPorUsuario };
