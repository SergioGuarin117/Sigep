// SERVICIO: tarea periodica que busca brotes cada ALERTAS_INTERVALO_MIN minutos (0 = apagada).
// Un fallo nunca tumba el servidor: se registra y se reintenta en la siguiente vuelta.
const env = require("../config/env");
const { ejecutarDeteccion } = require("./deteccionBrotes");

const ESPERA_INICIAL_MS = 20_000;
let temporizador = null;
let primera = null;
let enCurso = false;

async function vuelta(ejecutar) {
  if (enCurso) return; // la pasada anterior sigue corriendo
  enCurso = true;
  try {
    const r = await ejecutar({ origen: "tarea" });
    if (r && r.disponible && (r.creadas || r.actualizadas)) {
      console.log(`Brotes: ${r.creadas} alerta(s) creada(s), ${r.actualizadas} actualizada(s)`);
    }
  } catch (error) {
    console.error("Error en la deteccion periodica de brotes:", error && error.message);
  } finally {
    enCurso = false;
  }
}

function iniciarTareaBrotes({ intervaloMin = env.ALERTAS_INTERVALO_MIN, ejecutar = ejecutarDeteccion, esperaInicialMs = ESPERA_INICIAL_MS } = {}) {
  if (temporizador || !(intervaloMin > 0)) return false;
  temporizador = setInterval(() => vuelta(ejecutar), intervaloMin * 60_000);
  primera = setTimeout(() => vuelta(ejecutar), esperaInicialMs);
  temporizador.unref();
  primera.unref();
  return true;
}

function detenerTareaBrotes() {
  clearInterval(temporizador);
  clearTimeout(primera);
  temporizador = null;
  primera = null;
}

function estadoTarea() {
  return { activa: temporizador !== null, intervalo_min: env.ALERTAS_INTERVALO_MIN };
}

module.exports = { iniciarTareaBrotes, detenerTareaBrotes, estadoTarea, vuelta };
