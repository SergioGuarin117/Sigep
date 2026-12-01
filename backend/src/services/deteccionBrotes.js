// SERVICIO: orquesta una pasada de deteccion de brotes.
//   BD (casos por dia + vecinos con PostGIS) -> servicio de IA -> alertas (crear/actualizar).
// Un candado de PostgreSQL evita que dos pasadas corran a la vez (tarea periodica + boton manual,
// o varias instancias del backend).
const pool = require("../config/db");
const env = require("../config/env");
const alertaModel = require("../models/alertaModel");
const { construirPeticion, detectarBrotes, tituloAlerta } = require("./brotesIA");

const CANDADO = 727001;
let ultima = null; // { en, origen, resultado } de la ultima pasada, para el panel de estado

function resumen(resultado, origen) {
  ultima = { en: new Date().toISOString(), origen, resultado };
  return resultado;
}

function ultimaEjecucion() {
  return ultima;
}

async function pasada(opciones) {
  const dias = opciones.dias;
  const diasBase = opciones.diasBase;
  const zona = opciones.zona;
  const [albergues, filas, vecinos] = await Promise.all([
    alertaModel.alberguesActivos(),
    alertaModel.casosPorDia(diasBase + dias, zona),
    alertaModel.vecinos(opciones.radioKm * 1000),
  ]);
  const peticion = construirPeticion({ albergues, filas, vecinos, dias, diasBase });
  if (peticion.albergues.length === 0) {
    return { disponible: true, ia_consultada: false, brotes_detectados: 0, creadas: 0, actualizadas: 0, omitidas: 0, alertas: [] };
  }

  const ia = await detectarBrotes(peticion, opciones.ia);
  if (!ia.disponible) return { disponible: false, motivo: ia.motivo, ia_consultada: true };

  const nombres = new Map(albergues.map((a) => [Number(a.id), a.nombre]));
  const salida = { disponible: true, ia_consultada: true, version: ia.version, brotes_detectados: ia.brotes.length, creadas: 0, actualizadas: 0, omitidas: 0, alertas: [] };
  for (const b of ia.brotes) {
    const nombre = nombres.get(b.albergue_id);
    if (!nombre) continue; // el albergue dejo de estar activo mientras se analizaba
    const detalle = {
      motivos: b.motivos,
      avisos: b.avisos || [],
      esperados: b.esperados,
      p_valor: b.p_valor,
      tasa_ataque: b.tasa_ataque ?? null,
      vecinos_afectados: b.vecinos_afectados,
      dias_ventana: dias,
      dias_base: diasBase,
      version_modelo: ia.version,
    };
    const r = await alertaModel.guardarAlertaIA(b, { titulo: tituloAlerta(b.sindrome, nombre), dias, zona, detalle });
    if (r.accion === "creada") salida.creadas += 1;
    else if (r.accion === "actualizada") salida.actualizadas += 1;
    else salida.omitidas += 1;
    if (r.id) salida.alertas.push(r.id);
  }
  return salida;
}

async function ejecutarDeteccion({ origen = "manual", ...sobrescribir } = {}) {
  const opciones = {
    dias: env.ALERTAS_DIAS_VENTANA,
    diasBase: env.ALERTAS_DIAS_BASE,
    radioKm: env.ALERTAS_RADIO_KM,
    zona: env.ZONA_HORARIA,
    ia: undefined,
    ...sobrescribir,
  };
  const cliente = await pool.connect();
  try {
    const { rows } = await cliente.query("SELECT pg_try_advisory_lock($1) AS ok", [CANDADO]);
    if (!rows[0].ok) return { omitida: true, motivo: "en_curso" };
    try {
      return resumen(await pasada(opciones), origen);
    } finally {
      await cliente.query("SELECT pg_advisory_unlock($1)", [CANDADO]);
    }
  } finally {
    cliente.release();
  }
}

module.exports = { ejecutarDeteccion, ultimaEjecucion };
