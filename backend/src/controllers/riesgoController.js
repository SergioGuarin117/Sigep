// CONTROLADOR: factores de riesgo del albergue. Leer: cualquier sesion.
// Registrar: coordinador o personal del propio albergue.
const albergueModel = require("../models/albergueModel");
const riesgoModel = require("../models/riesgoModel");
const { calcularRiesgoAlbergue } = require("../services/riesgoAlbergue");
const { presentarRegistro, presentarRiesgo } = require("../views/riesgoView");

function fallo(res, error, texto) {
  console.error(`Error al ${texto}:`, error);
  res.status(500).json({ error: `No se pudo ${texto}` });
}

function calcular(albergue, registro) {
  return calcularRiesgoAlbergue({
    registro,
    capacidad: albergue.capacidad_personas,
    personas: Number(albergue.personas_alojadas),
  });
}

async function registrar(req, res) {
  try {
    const albergue = await albergueModel.buscarPorId(req.params.id);
    if (!albergue) return res.status(404).json({ error: "Albergue no encontrado" });
    const datos = { ...req.datos };
    if (datos.personas_alojadas == null) datos.personas_alojadas = Number(albergue.personas_alojadas);
    const registro = await riesgoModel.registrar(albergue.id, datos, req.usuario.id);
    res.status(201).json({
      mensaje: "Factores de riesgo registrados",
      registro: presentarRegistro(registro),
      riesgo: presentarRiesgo(albergue, registro, calcular(albergue, registro)),
    });
  } catch (error) {
    fallo(res, error, "registrar los factores de riesgo");
  }
}

async function historial(req, res) {
  try {
    const albergue = await albergueModel.buscarPorId(req.params.id);
    if (!albergue) return res.status(404).json({ error: "Albergue no encontrado" });
    const { registros, total } = await riesgoModel.historial(albergue.id, req.paginacion);
    res.json({ total, ...req.paginacion, registros: registros.map(presentarRegistro) });
  } catch (error) {
    fallo(res, error, "consultar el historial de factores");
  }
}

async function obtenerRiesgo(req, res) {
  try {
    const albergue = await albergueModel.buscarPorId(req.params.id);
    if (!albergue) return res.status(404).json({ error: "Albergue no encontrado" });
    const registro = await riesgoModel.ultimo(albergue.id);
    res.json({ riesgo: presentarRiesgo(albergue, registro, calcular(albergue, registro)) });
  } catch (error) {
    fallo(res, error, "calcular el riesgo del albergue");
  }
}

// Resumen de todos los albergues activos (ordenado: alto primero).
const ORDEN = { alto: 0, medio: 1, bajo: 2, sin_datos: 3 };
async function resumen(req, res) {
  try {
    const filas = await riesgoModel.ultimosDeActivos();
    const albergues = filas.map((f) => {
      const registro = f.id ? f : null;
      const riesgo = calcular({ capacidad_personas: f.capacidad_personas, personas_alojadas: f.personas_alojadas }, registro);
      return {
        albergue_id: f.albergue_id,
        albergue: f.nombre,
        nivel: riesgo.nivel,
        puntaje: riesgo.puntaje,
        factores: riesgo.factores,
        motivos: riesgo.motivos,
        desactualizado: riesgo.desactualizado,
        registrado_en: registro ? f.registrado_en : null,
      };
    });
    albergues.sort((a, b) => ORDEN[a.nivel] - ORDEN[b.nivel] || a.albergue.localeCompare(b.albergue));
    const conteo = { alto: 0, medio: 0, bajo: 0, sin_datos: 0 };
    albergues.forEach((a) => (conteo[a.nivel] += 1));
    res.json({ total: albergues.length, conteo, albergues });
  } catch (error) {
    fallo(res, error, "resumir el riesgo de los albergues");
  }
}

module.exports = { registrar, historial, obtenerRiesgo, resumen };
