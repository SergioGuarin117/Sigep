// CONTROLADOR: alertas epidemiologicas. Leer: cualquier sesion. Crear y cambiar estado: ver validarAlertas.js.
// La deteccion automatica (IA) la dispara la tarea periodica o el coordinador.
const alertaModel = require("../models/alertaModel");
const { presentarAlerta } = require("../views/alertaView");
const { responderErrorBD } = require("./erroresBD");
const { permisoSobreAlerta } = require("../middlewares/validarAlertas");
const { ejecutarDeteccion, ultimaEjecucion } = require("../services/deteccionBrotes");
const { estadoTarea } = require("../services/tareaBrotes");
const { estadoServicio } = require("../services/iaTriage");
const env = require("../config/env");

function fallo(res, error, texto) {
  console.error(`Error al ${texto}:`, error);
  res.status(500).json({ error: `No se pudo ${texto}` });
}

async function listar(req, res) {
  try {
    const [{ filas, total }, activas] = await Promise.all([
      alertaModel.listar(req.filtros, req.paginacion),
      alertaModel.conteoActivas(),
    ]);
    res.json({ total, ...req.paginacion, activas, alertas: filas.map(presentarAlerta) });
  } catch (error) {
    fallo(res, error, "listar las alertas");
  }
}

async function obtener(req, res) {
  try {
    const alerta = await alertaModel.buscarPorId(req.params.id);
    if (!alerta) return res.status(404).json({ error: "Alerta no encontrada" });
    res.json({ alerta: presentarAlerta(alerta) });
  } catch (error) {
    fallo(res, error, "consultar la alerta");
  }
}

async function crear(req, res) {
  try {
    const alerta = await alertaModel.crearManual(req.datos, req.usuario.id);
    res.status(201).json({ mensaje: "Alerta creada", alerta: presentarAlerta(alerta) });
  } catch (error) {
    if (responderErrorBD(error, res, { referencia: "El albergue indicado no existe" })) return;
    fallo(res, error, "crear la alerta");
  }
}

async function cambiarEstado(req, res) {
  try {
    const actual = await alertaModel.buscarPorId(req.params.id);
    if (!actual) return res.status(404).json({ error: "Alerta no encontrada" });
    const negado = permisoSobreAlerta(req.usuario, actual, req.datos.estado);
    if (negado) return res.status(403).json({ error: negado });
    const alerta = await alertaModel.cambiarEstado(actual.id, req.datos.estado, req.usuario.id, req.datos.nota);
    res.json({ mensaje: "Estado actualizado", alerta: presentarAlerta(alerta) });
  } catch (error) {
    fallo(res, error, "cambiar el estado de la alerta");
  }
}

// Ejecuta ahora una pasada de deteccion (el coordinador no tiene que esperar a la tarea periodica).
async function detectar(req, res) {
  try {
    const r = await ejecutarDeteccion({ origen: "manual" });
    if (r.omitida) return res.status(409).json({ error: "Ya hay una detección en curso. Intenta de nuevo en unos segundos." });
    if (!r.disponible) {
      return res.status(503).json({ error: "El servicio de IA no está disponible", motivo: r.motivo });
    }
    res.json({ mensaje: "Detección completada", ...r });
  } catch (error) {
    fallo(res, error, "ejecutar la detección de brotes");
  }
}

async function estadoDeteccion(req, res) {
  try {
    res.json({
      tarea: estadoTarea(),
      parametros: {
        dias_base: env.ALERTAS_DIAS_BASE,
        dias_ventana: env.ALERTAS_DIAS_VENTANA,
        radio_km: env.ALERTAS_RADIO_KM,
      },
      ultima: ultimaEjecucion(),
      ia: await estadoServicio(),
    });
  } catch (error) {
    fallo(res, error, "consultar el estado de la detección");
  }
}

module.exports = { listar, obtener, crear, cambiarEstado, detectar, estadoDeteccion };
