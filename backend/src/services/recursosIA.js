// SERVICIO: habla con el servicio de IA (POST /recursos/recomendar).
// Solo viajan cifras por centro (IPS o albergue) y recurso: nunca personas.
// Nunca lanza errores: si la IA no responde devuelve { disponible: false, motivo }.
const env = require("../config/env");

const TIPOS = ["cama", "medicamento", "insumo", "personal"];

function centroValido(c) {
  return c && (c.tipo === "ips" || c.tipo === "albergue") && Number.isInteger(c.id);
}

function recomendacionValida(r) {
  return (
    r && TIPOS.includes(r.tipo) && typeof r.clave === "string" && typeof r.etiqueta === "string" &&
    Number.isInteger(r.cantidad) && r.cantidad > 0 && centroValido(r.origen) && centroValido(r.destino) &&
    typeof r.justificacion === "string" && Number.isInteger(r.prioridad)
  );
}

function sinCubrirValido(s) {
  return s && TIPOS.includes(s.tipo) && typeof s.etiqueta === "string" && centroValido(s.centro) && Number.isInteger(s.faltante);
}

async function recomendarRecursos(peticion, { url = env.AI_SERVICE_URL, timeoutMs = env.AI_TIMEOUT_MS, activo = env.AI_ACTIVO } = {}) {
  if (!activo) return { disponible: false, motivo: "desactivada" };
  try {
    const respuesta = await fetch(`${url}/recursos/recomendar`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(peticion),
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!respuesta.ok) {
      console.error(`Servicio de IA (recursos) respondió ${respuesta.status}`);
      return { disponible: false, motivo: "error_servicio" };
    }
    const cuerpo = await respuesta.json();
    if (
      !cuerpo || !Array.isArray(cuerpo.recomendaciones) || !cuerpo.recomendaciones.every(recomendacionValida) ||
      !Array.isArray(cuerpo.sin_cubrir) || !cuerpo.sin_cubrir.every(sinCubrirValido) || typeof cuerpo.version !== "string"
    ) {
      console.error("Servicio de IA (recursos) devolvió una respuesta con formato inesperado");
      return { disponible: false, motivo: "respuesta_invalida" };
    }
    return { disponible: true, recomendaciones: cuerpo.recomendaciones, sin_cubrir: cuerpo.sin_cubrir, version: cuerpo.version };
  } catch (error) {
    const agotado = error && (error.name === "TimeoutError" || error.name === "AbortError");
    console.error("No se pudo consultar el servicio de IA (recursos):", error && error.message);
    return { disponible: false, motivo: agotado ? "tiempo_agotado" : "sin_conexion" };
  }
}

module.exports = { recomendarRecursos, recomendacionValida };
