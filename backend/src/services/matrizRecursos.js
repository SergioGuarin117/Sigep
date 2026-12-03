// SERVICIO PURO: matriz demanda vs. capacidad y necesidades/excedentes para el recomendador.
// No toca BD ni HTTP (se prueba con test/matrizRecursos.test.js).
//
// DEMANDA de camas = personas alojadas cuya ULTIMA evaluacion reciente indica que necesitan atencion hospitalaria
//   (estado critico -> UCI, grave -> urgencias, requiere traslado -> cama general). Se asigna a la IPS mas cercana.
// CAPACIDAD = camas libres de la IPS. Se conserva una reserva (15 % del total, minimo 1) para lo imprevisto.
const RESERVA_CAMAS = 0.15;
const TIPOS_CAMA = ["general", "uci", "urgencias"];
const ETIQUETA_CAMA = { general: "Camas generales", uci: "Camas UCI", urgencias: "Camas de urgencias" };
const GRAVEDAD = { deficit: 3, ajustado: 2, suficiente: 1, sin_datos: 0 };
const PERFIL_ALBERGUE = "Enfermería"; // lo que se pide a las IPS cuando un albergue tiene alertas activas

/** Texto comparable entre IPS y albergues: sin tildes, en minuscula y con espacios simples. */
function claveRecurso(texto) {
  return String(texto || "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase().trim().replace(/\s+/g, " ");
}

/** Tipo de cama que necesita una persona segun su ultima evaluacion (null = no necesita cama). */
function clasificarDemandaCama({ estado_clinico: estado, requiere_traslado: traslado } = {}) {
  if (estado === "critico") return "uci";
  if (estado === "grave") return "urgencias";
  if (traslado) return "general";
  return null;
}

function reservaCamas(total) {
  return total > 0 ? Math.max(1, Math.ceil(total * RESERVA_CAMAS)) : 0;
}

function estadoBalance(balance, reserva) {
  if (balance < 0) return "deficit";
  if (balance < reserva) return "ajustado";
  return "suficiente";
}

function peor(a, b) {
  return GRAVEDAD[b] > GRAVEDAD[a] ? b : a;
}

const demandaVacia = () => ({ general: 0, uci: 0, urgencias: 0 });

/** Celda de camas de una IPS para un tipo. */
function celdaCamas(camas, tipo, demanda) {
  const c = camas.find((x) => x.tipo === tipo) || { total: 0, ocupadas: 0 };
  const total = Number(c.total);
  const ocupadas = Number(c.ocupadas);
  const libres = total - ocupadas;
  const reserva = reservaCamas(total);
  if (total === 0 && demanda === 0) {
    return { tipo, total, ocupadas, libres, demanda, reserva, balance: 0, estado: "sin_datos" };
  }
  const balance = libres - demanda;
  return { tipo, total, ocupadas, libres, demanda, reserva, balance, estado: estadoBalance(balance, reserva) };
}

function estadoInventario(items) {
  const bajos = items.filter((i) => i.stock_minimo > 0 && i.cantidad < i.stock_minimo);
  const agotados = bajos.filter((i) => i.cantidad === 0);
  const estado = agotados.length ? "deficit" : bajos.length ? "ajustado" : items.length ? "suficiente" : "sin_datos";
  return { estado, bajos: bajos.length };
}

function estadoPersonal(personal) {
  const util = personal.filter((p) => p.total > 0);
  if (!util.length) return "sin_datos";
  if (util.some((p) => p.disponibles === 0)) return "deficit";
  if (util.some((p) => p.disponibles * 4 < p.total)) return "ajustado";
  return "suficiente";
}

/** Personal que se pide a las IPS por las alertas activas del albergue (2 por critica, 1 por alta; maximo 3). */
function personalRequerido(alertas = {}) {
  return Math.min(3, (alertas.critica || 0) * 2 + (alertas.alta || 0));
}

/**
 * ips: [{ id, nombre, nivel_atencion, camas, inventario, personal, demanda: {general, uci, urgencias} }]
 * albergues: [{ id, nombre, personas_alojadas, ips_id, distancia_m, demanda, alertas: {critica, alta, moderada} }]
 */
function construirMatriz({ ips = [], albergues = [] }) {
  const filasIps = ips.map((i) => {
    const demanda = { ...demandaVacia(), ...(i.demanda || {}) };
    const camas = TIPOS_CAMA.map((t) => celdaCamas(i.camas || [], t, demanda[t]));
    const inv = estadoInventario(i.inventario || []);
    const personal = i.personal || [];
    const estadoPers = estadoPersonal(personal);
    let estado = "sin_datos";
    for (const e of [...camas.map((c) => c.estado), inv.estado, estadoPers]) estado = peor(estado, e);
    return {
      ips_id: i.id,
      ips: i.nombre,
      nivel_atencion: i.nivel_atencion ?? null,
      latitud: i.latitud ?? null,
      longitud: i.longitud ?? null,
      estado,
      camas,
      inventario: { estado: inv.estado, items_bajo_minimo: inv.bajos },
      personal: {
        estado: estadoPers,
        total: personal.reduce((a, p) => a + Number(p.total), 0),
        disponibles: personal.reduce((a, p) => a + Number(p.disponibles), 0),
      },
    };
  });

  const recursos = TIPOS_CAMA.map((tipo) => {
    const celdas = filasIps.map((f) => f.camas.find((c) => c.tipo === tipo));
    const suma = (k) => celdas.reduce((a, c) => a + c[k], 0);
    const total = suma("total");
    const demanda = suma("demanda");
    const libres = suma("libres");
    const balance = libres - demanda;
    return {
      tipo: "cama", clave: tipo, etiqueta: ETIQUETA_CAMA[tipo],
      total, ocupadas: suma("ocupadas"), libres, demanda, balance,
      estado: total === 0 && demanda === 0 ? "sin_datos" : estadoBalance(balance, reservaCamas(total)),
    };
  });
  const personalTotal = filasIps.reduce((a, f) => a + f.personal.total, 0);
  const personalLibre = filasIps.reduce((a, f) => a + f.personal.disponibles, 0);
  const personalPedido = albergues.reduce((a, g) => a + personalRequerido(g.alertas), 0);
  recursos.push({
    tipo: "personal", clave: claveRecurso(PERFIL_ALBERGUE), etiqueta: "Personal de salud",
    total: personalTotal, ocupadas: personalTotal - personalLibre, libres: personalLibre,
    demanda: personalPedido, balance: personalLibre - personalPedido,
    estado: personalTotal === 0 && personalPedido === 0 ? "sin_datos" : estadoBalance(personalLibre - personalPedido, 0),
  });

  const filasAlbergues = albergues.map((g) => ({
    albergue_id: g.id,
    albergue: g.nombre,
    latitud: g.latitud ?? null,
    longitud: g.longitud ?? null,
    personas_alojadas: g.personas_alojadas ?? 0,
    ips_asignada: g.ips_id ? { id: g.ips_id, nombre: (ips.find((i) => i.id === g.ips_id) || {}).nombre ?? null, distancia_m: g.distancia_m ?? null } : null,
    demanda: { ...demandaVacia(), ...(g.demanda || {}) },
    alertas_activas: { critica: 0, alta: 0, moderada: 0, ...(g.alertas || {}) },
    personal_requerido: personalRequerido(g.alertas),
  }));

  return {
    resumen: {
      ips: filasIps.length,
      ips_en_deficit: filasIps.filter((f) => f.estado === "deficit").length,
      ips_ajustadas: filasIps.filter((f) => f.estado === "ajustado").length,
      albergues: filasAlbergues.length,
      albergues_sin_ips: filasAlbergues.filter((g) => !g.ips_asignada).length,
      demanda_camas: filasAlbergues.reduce((a, g) => a + g.demanda.general + g.demanda.uci + g.demanda.urgencias, 0),
    },
    recursos,
    ips: filasIps,
    albergues: filasAlbergues,
  };
}

/**
 * Convierte la matriz en lo que entiende el recomendador:
 *   necesidades: lo que le falta a un centro; excedentes: lo que le sobra (por encima de un colchon propio).
 * Entradas: las mismas que construirMatriz. Devuelve { necesidades, excedentes }.
 */
function derivarNecesidades({ ips = [], albergues = [] }) {
  const necesidades = [];
  const excedentes = [];
  const centroIps = (i) => ({ tipo: "ips", id: i.id, nombre: i.nombre });
  const nec = (centro, tipo, etiqueta, faltante, prioridad) => {
    if (faltante > 0) necesidades.push({ tipo, clave: claveRecurso(etiqueta), etiqueta, centro, faltante, prioridad });
  };
  const exc = (centro, tipo, etiqueta, disponible) => {
    if (disponible > 0) excedentes.push({ tipo, clave: claveRecurso(etiqueta), etiqueta, centro, disponible });
  };

  for (const i of ips) {
    const centro = centroIps(i);
    const demanda = { ...demandaVacia(), ...(i.demanda || {}) };

    for (const tipo of TIPOS_CAMA) {
      const c = celdaCamas(i.camas || [], tipo, demanda[tipo]);
      if (c.estado === "sin_datos") continue;
      const etiqueta = ETIQUETA_CAMA[tipo];
      if (c.estado === "deficit") nec(centro, "cama", etiqueta, c.reserva - c.balance, tipo === "general" ? 2 : 3);
      else if (c.estado === "ajustado") nec(centro, "cama", etiqueta, c.reserva - c.balance, 1);
      else exc(centro, "cama", etiqueta, c.balance - c.reserva); // el donante conserva su propia reserva
    }

    for (const it of i.inventario || []) {
      if (!(it.stock_minimo > 0)) continue;
      const etiqueta = it.nombre;
      if (it.cantidad < it.stock_minimo) {
        nec(centro, it.categoria, etiqueta, it.stock_minimo - it.cantidad, it.cantidad === 0 ? 3 : 2);
      } else {
        exc(centro, it.categoria, etiqueta, it.cantidad - Math.ceil(it.stock_minimo * 1.5));
      }
    }

    for (const p of i.personal || []) {
      if (!(p.total > 0)) continue;
      const etiqueta = p.perfil;
      const minimo = Math.ceil(p.total / 4);
      if (p.disponibles < minimo) nec(centro, "personal", etiqueta, minimo - p.disponibles, p.disponibles === 0 ? 3 : 2);
      else exc(centro, "personal", etiqueta, p.disponibles - Math.ceil(p.total / 2));
    }
  }

  for (const g of albergues) {
    nec({ tipo: "albergue", id: g.id, nombre: g.nombre }, "personal", PERFIL_ALBERGUE, personalRequerido(g.alertas), (g.alertas || {}).critica ? 3 : 2);
  }
  return { necesidades, excedentes };
}

/**
 * Descuenta lo ya aprobado (todavia sin ejecutar) para no recomendarlo dos veces.
 * aprobadas: [{ tipo, descripcion, cantidad, origen: {tipo,id}, destino: {tipo,id} }]
 */
function descontarComprometidas(necesidades, excedentes, aprobadas = []) {
  const llave = (tipo, clave, centro) => `${tipo}|${clave}|${centro.tipo}:${centro.id}`;
  const haciaDestino = new Map();
  const desdeOrigen = new Map();
  for (const a of aprobadas) {
    const clave = claveRecurso(a.descripcion);
    const kd = llave(a.tipo, clave, a.destino);
    const ko = llave(a.tipo, clave, a.origen);
    haciaDestino.set(kd, (haciaDestino.get(kd) || 0) + a.cantidad);
    desdeOrigen.set(ko, (desdeOrigen.get(ko) || 0) + a.cantidad);
  }
  return {
    necesidades: necesidades
      .map((n) => ({ ...n, faltante: n.faltante - (haciaDestino.get(llave(n.tipo, n.clave, n.centro)) || 0) }))
      .filter((n) => n.faltante > 0),
    excedentes: excedentes
      .map((e) => ({ ...e, disponible: e.disponible - (desdeOrigen.get(llave(e.tipo, e.clave, e.centro)) || 0) }))
      .filter((e) => e.disponible > 0),
  };
}

/** Solo las distancias entre centros que aparecen en alguna necesidad o excedente (la IA no necesita mas). */
function filtrarDistancias(distancias, necesidades, excedentes) {
  const usados = new Set([...necesidades, ...excedentes].map((x) => `${x.centro.tipo}:${x.centro.id}`));
  return distancias
    .filter((d) => usados.has(`${d.origen_tipo}:${d.origen_id}`) && usados.has(`${d.destino_tipo}:${d.destino_id}`))
    .map((d) => ({
      origen: { tipo: d.origen_tipo, id: Number(d.origen_id) },
      destino: { tipo: d.destino_tipo, id: Number(d.destino_id) },
      metros: Math.max(0, Math.round(Number(d.metros))),
    }));
}

module.exports = {
  RESERVA_CAMAS, TIPOS_CAMA, ETIQUETA_CAMA, PERFIL_ALBERGUE,
  claveRecurso, clasificarDemandaCama, reservaCamas, personalRequerido,
  construirMatriz, derivarNecesidades, descontarComprometidas, filtrarDistancias,
};
