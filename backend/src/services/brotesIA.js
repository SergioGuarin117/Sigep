// SERVICIO: arma la consulta de brotes y habla con el servicio de IA (POST /brotes/detectar).
// Solo viajan cifras agregadas por albergue y dia: nunca pacientes. Nunca lanza errores:
// si la IA no responde devuelve { disponible: false, motivo }.
const env = require("../config/env");

const SINDROMES_VIGILADOS = ["febril", "gastrointestinal", "respiratorio"];
const NIVELES_ALERTA = ["moderada", "alta", "critica"];

/**
 * filas: [{ albergue_id, sindrome, hace_dias, casos }] (hace_dias 0 = hoy).
 * Devuelve Map albergue_id -> { sindrome: [conteos del dia mas antiguo al mas reciente] }.
 */
function armarSeries(filas, totalDias) {
  const mapa = new Map();
  for (const f of filas) {
    if (!SINDROMES_VIGILADOS.includes(f.sindrome)) continue;
    if (f.hace_dias < 0 || f.hace_dias >= totalDias) continue;
    const id = Number(f.albergue_id);
    if (!mapa.has(id)) mapa.set(id, {});
    const series = mapa.get(id);
    if (!series[f.sindrome]) series[f.sindrome] = new Array(totalDias).fill(0);
    series[f.sindrome][totalDias - 1 - f.hace_dias] += Number(f.casos);
  }
  return mapa;
}

/**
 * albergues: [{ id, poblacion }]; vecinos: [{ albergue_id, vecino_id, distancia_m }].
 * Solo se envian los albergues con casos recientes (los demas no pueden generar senal).
 */
function construirPeticion({ albergues, filas, vecinos, dias, diasBase }) {
  const total = diasBase + dias;
  const series = armarSeries(filas, total);
  const conCasos = new Set(
    [...series.entries()]
      .filter(([, porSindrome]) => Object.values(porSindrome).some((s) => s.slice(diasBase).some((n) => n > 0)))
      .map(([id]) => id)
  );
  const porAlbergue = new Map(albergues.map((a) => [Number(a.id), a]));
  return {
    dias,
    albergues: [...conCasos].filter((id) => porAlbergue.has(id)).map((id) => ({
      id,
      poblacion: Math.max(0, Number(porAlbergue.get(id).poblacion) || 0),
      vecinos: vecinos
        .filter((v) => Number(v.albergue_id) === id && conCasos.has(Number(v.vecino_id)))
        .map((v) => ({ id: Number(v.vecino_id), distancia_m: Math.round(Number(v.distancia_m)) })),
      series: series.get(id),
    })),
  };
}

function broteValido(b) {
  return (
    b && Number.isInteger(b.albergue_id) && SINDROMES_VIGILADOS.includes(b.sindrome) &&
    NIVELES_ALERTA.includes(b.nivel) && Number.isInteger(b.casos_ventana) &&
    typeof b.riesgo === "number" && b.riesgo >= 0 && b.riesgo <= 1 &&
    Array.isArray(b.motivos) && Array.isArray(b.vecinos_afectados)
  );
}

async function detectarBrotes(peticion, { url = env.AI_SERVICE_URL, timeoutMs = env.AI_TIMEOUT_MS, activo = env.AI_ACTIVO } = {}) {
  if (!activo) return { disponible: false, motivo: "desactivada" };
  try {
    const respuesta = await fetch(`${url}/brotes/detectar`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(peticion),
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!respuesta.ok) {
      console.error(`Servicio de IA (brotes) respondió ${respuesta.status}`);
      return { disponible: false, motivo: "error_servicio" };
    }
    const cuerpo = await respuesta.json();
    if (!cuerpo || !Array.isArray(cuerpo.brotes) || !cuerpo.brotes.every(broteValido) || typeof cuerpo.version !== "string") {
      console.error("Servicio de IA (brotes) devolvió una respuesta con formato inesperado");
      return { disponible: false, motivo: "respuesta_invalida" };
    }
    return { disponible: true, brotes: cuerpo.brotes, analizados: cuerpo.analizados, version: cuerpo.version };
  } catch (error) {
    const agotado = error && (error.name === "TimeoutError" || error.name === "AbortError");
    console.error("No se pudo consultar el servicio de IA (brotes):", error && error.message);
    return { disponible: false, motivo: agotado ? "tiempo_agotado" : "sin_conexion" };
  }
}

const ETIQUETA_SINDROME = { febril: "febril", gastrointestinal: "gastrointestinal", respiratorio: "respiratorio" };

function tituloAlerta(sindrome, albergue) {
  return `Posible brote ${ETIQUETA_SINDROME[sindrome] || sindrome} en ${albergue}`;
}

module.exports = {
  SINDROMES_VIGILADOS, NIVELES_ALERTA, armarSeries, construirPeticion, detectarBrotes, tituloAlerta,
};
