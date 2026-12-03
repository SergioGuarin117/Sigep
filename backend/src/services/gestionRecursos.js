// SERVICIO: orquesta la matriz demanda vs. capacidad y la generacion de recomendaciones.
//   BD (camas, inventario, personal, demanda de los albergues, PostGIS) -> matriz
//   -> necesidades y excedentes -> servicio de IA -> recomendaciones "sugeridas".
// Un candado de PostgreSQL evita que dos generaciones corran a la vez.
const pool = require("../config/db");
const env = require("../config/env");
const ipsModel = require("../models/ipsModel");
const recursosModel = require("../models/recursosModel");
const { recomendarRecursos } = require("./recursosIA");
const {
  RESERVA_CAMAS, clasificarDemandaCama, construirMatriz, derivarNecesidades, descontarComprometidas, filtrarDistancias,
} = require("./matrizRecursos");

const CANDADO = 727002;

/** Une los datos de la BD en la forma que entienden los servicios puros. */
async function reunirDatos(horas = env.RECURSOS_HORAS_DEMANDA) {
  const lista = await ipsModel.listar({ activo: true });
  const [capacidad, albergues, demandaFilas, alertasFilas, coordenadas] = await Promise.all([
    ipsModel.capacidadDe(lista.map((i) => i.id)),
    recursosModel.alberguesConIps(),
    recursosModel.demandaPorAlbergue(horas),
    recursosModel.alertasActivasPorAlbergue(),
    recursosModel.coordenadasIps(),
  ]);
  const coordenadasIps = new Map(coordenadas.map((c) => [Number(c.id), c]));
  const numero = (v) => (v == null ? null : Number(v));

  const demandaAlbergue = new Map();
  for (const f of demandaFilas) {
    const tipo = clasificarDemandaCama(f);
    if (!tipo) continue;
    const d = demandaAlbergue.get(Number(f.albergue_id)) || { general: 0, uci: 0, urgencias: 0 };
    d[tipo] += f.n;
    demandaAlbergue.set(Number(f.albergue_id), d);
  }
  const alertas = new Map();
  for (const f of alertasFilas) {
    const a = alertas.get(Number(f.albergue_id)) || { critica: 0, alta: 0, moderada: 0 };
    a[f.nivel] = f.n;
    alertas.set(Number(f.albergue_id), a);
  }

  const alberguesDatos = albergues.map((a) => ({
    id: Number(a.id),
    nombre: a.nombre,
    personas_alojadas: a.personas_alojadas,
    ips_id: a.ips_id == null ? null : Number(a.ips_id),
    distancia_m: a.distancia_m,
    latitud: numero(a.latitud),
    longitud: numero(a.longitud),
    demanda: demandaAlbergue.get(Number(a.id)) || { general: 0, uci: 0, urgencias: 0 },
    alertas: alertas.get(Number(a.id)) || { critica: 0, alta: 0, moderada: 0 },
  }));

  const demandaIps = new Map();
  for (const a of alberguesDatos) {
    if (a.ips_id == null) continue;
    const d = demandaIps.get(a.ips_id) || { general: 0, uci: 0, urgencias: 0 };
    for (const k of Object.keys(d)) d[k] += a.demanda[k];
    demandaIps.set(a.ips_id, d);
  }

  const ips = lista.map((i) => {
    const c = capacidad.get(String(i.id));
    return {
      id: Number(i.id),
      nombre: i.nombre,
      nivel_atencion: i.nivel_atencion,
      latitud: numero((coordenadasIps.get(Number(i.id)) || {}).latitud),
      longitud: numero((coordenadasIps.get(Number(i.id)) || {}).longitud),
      camas: c.camas.map((x) => ({ tipo: x.tipo, total: Number(x.total), ocupadas: Number(x.ocupadas) })),
      inventario: c.inventario.map((x) => ({
        categoria: x.categoria, nombre: x.nombre, unidad: x.unidad, cantidad: Number(x.cantidad), stock_minimo: Number(x.stock_minimo),
      })),
      personal: c.personal.map((x) => ({ perfil: x.perfil, total: Number(x.total), disponibles: Number(x.disponibles) })),
      demanda: demandaIps.get(Number(i.id)) || { general: 0, uci: 0, urgencias: 0 },
    };
  });
  return { ips, albergues: alberguesDatos };
}

async function obtenerMatriz() {
  const datos = await reunirDatos();
  return {
    generada_en: new Date().toISOString(),
    parametros: { horas_demanda: env.RECURSOS_HORAS_DEMANDA, reserva_camas: RESERVA_CAMAS },
    ...construirMatriz(datos),
  };
}

const centroLlave = (c) => `${c.tipo}:${c.id}`;
const columnasCentro = (c, prefijo) => ({
  [`${prefijo}_ips_id`]: c.tipo === "ips" ? c.id : null,
  [`${prefijo}_albergue_id`]: c.tipo === "albergue" ? c.id : null,
});

async function pasada() {
  const datos = await reunirDatos();
  const { necesidades, excedentes } = derivarNecesidades(datos);
  const comprometidas = (await recursosModel.aprobadas()).map((a) => ({
    tipo: a.tipo,
    descripcion: a.descripcion,
    cantidad: a.cantidad,
    origen: a.origen_ips_id ? { tipo: "ips", id: Number(a.origen_ips_id) } : { tipo: "albergue", id: Number(a.origen_albergue_id) },
    destino: a.destino_ips_id ? { tipo: "ips", id: Number(a.destino_ips_id) } : { tipo: "albergue", id: Number(a.destino_albergue_id) },
  }));
  const pendientes = descontarComprometidas(necesidades, excedentes, comprometidas);

  let recomendaciones = [];
  let sinCubrir = [];
  let version = null;
  if (pendientes.necesidades.length && pendientes.excedentes.length) {
    const distancias = filtrarDistancias(await recursosModel.distancias(), pendientes.necesidades, pendientes.excedentes);
    const ia = await recomendarRecursos({ necesidades: pendientes.necesidades, excedentes: pendientes.excedentes, distancias });
    if (!ia.disponible) return { disponible: false, motivo: ia.motivo };
    version = ia.version;
    // Defensa: solo se guarda lo que sale de un excedente enviado y llega a una necesidad enviada.
    const origenes = new Set(pendientes.excedentes.map((e) => `${e.tipo}|${e.clave}|${centroLlave(e.centro)}`));
    const destinos = new Set(pendientes.necesidades.map((n) => `${n.tipo}|${n.clave}|${centroLlave(n.centro)}`));
    recomendaciones = ia.recomendaciones.filter(
      (r) => origenes.has(`${r.tipo}|${r.clave}|${centroLlave(r.origen)}`) && destinos.has(`${r.tipo}|${r.clave}|${centroLlave(r.destino)}`)
    );
    sinCubrir = ia.sin_cubrir;
  } else {
    sinCubrir = pendientes.necesidades.map((n) => ({
      tipo: n.tipo, clave: n.clave, etiqueta: n.etiqueta, centro: n.centro, faltante: n.faltante, prioridad: n.prioridad,
    }));
  }

  const filas = recomendaciones.map((r) => ({
    tipo: r.tipo,
    descripcion: r.etiqueta.slice(0, 200),
    cantidad: r.cantidad,
    ...columnasCentro(r.origen, "origen"),
    ...columnasCentro(r.destino, "destino"),
    justificacion: r.justificacion,
  }));
  const { ids, reemplazadas } = await recursosModel.reemplazarSugeridas(filas);
  return {
    disponible: true,
    version,
    necesidades: pendientes.necesidades.length,
    generadas: ids.length,
    reemplazadas,
    ya_aprobadas: comprometidas.length,
    sin_cubrir: sinCubrir.map((s) => ({
      tipo: s.tipo, recurso: s.etiqueta, centro: s.centro.nombre || `${s.centro.tipo} ${s.centro.id}`,
      faltante: s.faltante, prioridad: s.prioridad,
    })),
    recomendaciones: ids,
  };
}

/** Genera las recomendaciones. Devuelve { omitida: true } si ya hay una generacion en curso. */
async function generarRecomendaciones() {
  const cliente = await pool.connect();
  try {
    const { rows } = await cliente.query("SELECT pg_try_advisory_lock($1) AS ok", [CANDADO]);
    if (!rows[0].ok) return { omitida: true, motivo: "en_curso" };
    try {
      return await pasada();
    } finally {
      await cliente.query("SELECT pg_advisory_unlock($1)", [CANDADO]);
    }
  } finally {
    cliente.release();
  }
}

module.exports = { reunirDatos, obtenerMatriz, generarRecomendaciones };
