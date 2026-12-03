// MODELO: consultas de los reportes y las exportaciones. Solo lectura. No conoce HTTP.
// Nunca devuelve nombres, documentos ni telefonos: los informes son anonimos.
const pool = require("../config/db");
const { serieDiaria, rangoUltimosDias, edadEnAnios } = require("../services/reportes");

// Tope de filas por exportacion (protege al servidor y al telefono).
const LIMITE_EXPORTACION = 20000;

// Ultima evaluacion de triage de cada paciente.
const ULTIMA_EVALUACION = `
  LEFT JOIN LATERAL (
    SELECT e.sindrome, e.estado_clinico, e.requiere_traslado, e.evaluado_en,
           COALESCE(e.nivel_final, e.nivel_sugerido_ia) AS nivel
    FROM evaluaciones_triage e
    WHERE e.paciente_id = p.id
    ORDER BY e.evaluado_en DESC, e.id DESC
    LIMIT 1
  ) t ON TRUE`;

// Condiciones comunes: albergue y rango de dias (en la zona horaria configurada).
function condicionesPacientes({ albergueId, desde, hasta }, zona) {
  const condiciones = [];
  const valores = [];
  const agregar = (sql, valor) => { valores.push(valor); condiciones.push(sql.replace("?", `$${valores.length}`)); };
  if (albergueId) agregar("p.albergue_id = ?", albergueId);
  if (desde) agregar(`(p.creado_en AT TIME ZONE '${zona}')::date >= ?::date`, desde);
  if (hasta) agregar(`(p.creado_en AT TIME ZONE '${zona}')::date <= ?::date`, hasta);
  return { where: condiciones.length ? `WHERE ${condiciones.join(" AND ")}` : "", valores };
}

// La zona viene de la configuracion (no del usuario); aun asi se valida antes de interpolarla.
function zonaSegura(zona) {
  if (!/^[A-Za-z_]+(\/[A-Za-z_+\-0-9]+)*$/.test(zona)) throw new Error("ZONA_HORARIA no válida");
  return zona;
}

async function hoy(zona) {
  const r = await pool.query(`SELECT TO_CHAR((NOW() AT TIME ZONE '${zonaSegura(zona)}')::date, 'YYYY-MM-DD') AS hoy`);
  return r.rows[0].hoy;
}

// ---------------------------------------------------------------- balance
async function resumen({ albergueId, dias, zona }) {
  zona = zonaSegura(zona);
  const fechaHoy = await hoy(zona);
  const { desde, hasta } = rangoUltimosDias(fechaHoy, dias);
  const filtro = albergueId ? "AND p.albergue_id = $1" : "";
  const filtroAlerta = albergueId ? "AND a.albergue_id = $1" : "";
  const valores = albergueId ? [albergueId] : [];

  const [totales, porDia, activos, alertas] = await Promise.all([
    pool.query(
      `SELECT COUNT(*)::int AS registrados,
              COUNT(*) FILTER (WHERE NOT p.cerrado)::int AS activos,
              COUNT(*) FILTER (WHERE p.cerrado)::int AS cerrados,
              COUNT(*) FILTER (WHERE p.creado_en >= NOW() - INTERVAL '24 hours')::int AS nuevos_24h,
              COUNT(*) FILTER (WHERE t.evaluado_en IS NULL)::int AS sin_evaluacion
       FROM pacientes p ${ULTIMA_EVALUACION} WHERE TRUE ${filtro}`,
      valores
    ),
    pool.query(
      `SELECT TO_CHAR((p.creado_en AT TIME ZONE '${zona}')::date, 'YYYY-MM-DD') AS dia, COUNT(*)::int AS casos
       FROM pacientes p
       WHERE (p.creado_en AT TIME ZONE '${zona}')::date BETWEEN '${desde}'::date AND '${hasta}'::date ${filtro}
       GROUP BY 1`,
      valores
    ),
    pool.query(
      `SELECT t.nivel::text AS nivel, t.sindrome::text AS sindrome, t.requiere_traslado, COUNT(*)::int AS n
       FROM pacientes p ${ULTIMA_EVALUACION}
       WHERE NOT p.cerrado AND t.evaluado_en IS NOT NULL ${filtro}
       GROUP BY 1, 2, 3`,
      valores
    ),
    pool.query(
      `SELECT a.nivel::text AS nivel, (a.estado = 'resuelta') AS resuelta, COUNT(*)::int AS n
       FROM alertas_epidemiologicas a WHERE TRUE ${filtroAlerta} GROUP BY 1, 2`,
      valores
    ),
  ]);

  const niveles = { verde: 0, amarillo: 0, rojo: 0, negro: 0, sin_nivel: 0 };
  const sindromes = { febril: 0, gastrointestinal: 0, respiratorio: 0, trauma: 0, otro: 0 };
  let traslado = 0;
  activos.rows.forEach((f) => {
    niveles[f.nivel || "sin_nivel"] += f.n;
    sindromes[f.sindrome] += f.n;
    if (f.requiere_traslado) traslado += f.n;
  });
  const alertasActivas = { critica: 0, alta: 0, moderada: 0 };
  let resueltas = 0;
  alertas.rows.forEach((f) => {
    if (f.resuelta) resueltas += f.n;
    else alertasActivas[f.nivel] += f.n;
  });

  const serie = serieDiaria(desde, hasta, porDia.rows);
  return {
    periodo: { desde, hasta, dias, zona_horaria: zona },
    casos: {
      ...totales.rows[0],
      en_periodo: serie.reduce((s, d) => s + d.casos, 0),
      requieren_traslado: traslado,
      por_dia: serie,
    },
    triage_activos: niveles,
    sindromes_activos: sindromes,
    alertas: { activas: alertasActivas, resueltas },
  };
}

// ---------------------------------------------------------------- exportaciones
async function casos(filtros, zona) {
  zona = zonaSegura(zona);
  const { where, valores } = condicionesPacientes(filtros, zona);
  const r = await pool.query(
    `SELECT p.numero, al.nombre AS albergue, p.sexo, p.fecha_nacimiento, p.gestante, p.cerrado,
            p.creado_en, t.nivel::text AS nivel, t.sindrome::text AS sindrome,
            t.estado_clinico::text AS estado_clinico, t.requiere_traslado, t.evaluado_en
     FROM pacientes p LEFT JOIN albergues al ON al.id = p.albergue_id ${ULTIMA_EVALUACION}
     ${where} ORDER BY p.creado_en DESC, p.id DESC LIMIT ${LIMITE_EXPORTACION}`,
    valores
  );
  const ahora = new Date();
  return r.rows.map((f) => ({
    numero: `P-${String(f.numero).padStart(3, "0")}`,
    albergue: f.albergue,
    sexo: f.sexo,
    edad: edadEnAnios(f.fecha_nacimiento, ahora),
    gestante: f.gestante,
    estado: f.cerrado ? "cerrado" : "activo",
    nivel: f.nivel,
    sindrome: f.sindrome,
    estado_clinico: f.estado_clinico,
    requiere_traslado: f.requiere_traslado,
    registrado_en: f.creado_en,
    evaluado_en: f.evaluado_en,
  }));
}

async function alertas({ albergueId, desde, hasta }, zona) {
  zona = zonaSegura(zona);
  const condiciones = [];
  const valores = [];
  const agregar = (sql, valor) => { valores.push(valor); condiciones.push(sql.replace("?", `$${valores.length}`)); };
  if (albergueId) agregar("a.albergue_id = ?", albergueId);
  if (desde) agregar(`(a.creada_en AT TIME ZONE '${zona}')::date >= ?::date`, desde);
  if (hasta) agregar(`(a.creada_en AT TIME ZONE '${zona}')::date <= ?::date`, hasta);
  const where = condiciones.length ? `WHERE ${condiciones.join(" AND ")}` : "";
  const r = await pool.query(
    `SELECT a.id, al.nombre AS albergue, a.sindrome::text AS sindrome, a.nivel::text AS nivel,
            a.estado::text AS estado, a.titulo, a.casos_detectados, a.riesgo_ia, a.origen::text AS origen,
            a.creada_en, a.actualizado_en
     FROM alertas_epidemiologicas a LEFT JOIN albergues al ON al.id = a.albergue_id
     ${where} ORDER BY a.creada_en DESC, a.id DESC LIMIT ${LIMITE_EXPORTACION}`,
    valores
  );
  return r.rows.map((f) => ({ ...f, riesgo_ia: f.riesgo_ia === null ? null : Number(f.riesgo_ia) }));
}

module.exports = { resumen, casos, alertas, LIMITE_EXPORTACION };
