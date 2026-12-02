// CONTROLADOR: recomendaciones de recursos.
// Leer: coordinador, medico de triage y director de IPS (este ultimo solo las que involucran a su IPS).
// Generar y decidir (aprobar, rechazar, ejecutar): solo el coordinador municipal.
const recursosModel = require("../models/recursosModel");
const { presentarRecomendacion } = require("../views/recomendacionView");
const { generarRecomendaciones } = require("../services/gestionRecursos");
const { PREVIOS } = require("../middlewares/validarRecomendaciones");
const { ROLES } = require("../constants/roles");

function fallo(res, error, texto) {
  console.error(`Error al ${texto}:`, error);
  res.status(500).json({ error: `No se pudo ${texto}` });
}

// El director de IPS solo ve lo que le toca; sin IPS asignada no ve nada.
function ipsDelUsuario(usuario) {
  if (usuario.rol !== ROLES.DIRECTOR_IPS) return undefined;
  return usuario.ips_id == null ? null : Number(usuario.ips_id);
}

async function listar(req, res) {
  try {
    const ipsId = ipsDelUsuario(req.usuario);
    if (ipsId === null) {
      return res.json({ total: 0, ...req.paginacion, sugeridas: 0, recomendaciones: [] });
    }
    const { filas, total, sugeridas } = await recursosModel.listar({ ...req.filtros, ipsId }, req.paginacion);
    res.json({ total, ...req.paginacion, sugeridas, recomendaciones: filas.map(presentarRecomendacion) });
  } catch (error) {
    fallo(res, error, "listar las recomendaciones");
  }
}

async function generar(req, res) {
  try {
    const r = await generarRecomendaciones();
    if (r.omitida) return res.status(409).json({ error: "Ya hay una generación en curso. Intenta de nuevo en unos segundos." });
    if (!r.disponible) return res.status(503).json({ error: "El servicio de IA no está disponible", motivo: r.motivo });
    res.json({ mensaje: "Recomendaciones generadas", ...r });
  } catch (error) {
    fallo(res, error, "generar las recomendaciones");
  }
}

async function decidir(req, res) {
  try {
    const nuevo = req.datos.estado;
    const actual = await recursosModel.buscarPorId(req.params.id);
    if (!actual) return res.status(404).json({ error: "Recomendación no encontrada" });
    const cambiada = await recursosModel.decidir(actual.id, PREVIOS[nuevo], nuevo, req.usuario.id);
    if (!cambiada) {
      const ahora = await recursosModel.buscarPorId(actual.id);
      return res.status(409).json({ error: `Una recomendación ${ahora.estado} no puede pasar a ${nuevo}` });
    }
    res.json({ mensaje: "Estado actualizado", recomendacion: presentarRecomendacion(cambiada) });
  } catch (error) {
    fallo(res, error, "actualizar la recomendación");
  }
}

module.exports = { listar, generar, decidir };
