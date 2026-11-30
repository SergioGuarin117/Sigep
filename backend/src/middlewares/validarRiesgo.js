// MIDDLEWARES: cuerpo y permisos de los factores de riesgo de un albergue.
const { validarCampos, leerPaginacion } = require("./validacion");
const { NIVELES_FACTOR } = require("../services/riesgoAlbergue");
const { ROLES } = require("../constants/roles");

const ESQUEMA_FACTORES = {
  calidad_agua: { tipo: "enum", valores: NIVELES_FACTOR, requerido: true, noNulo: true },
  hacinamiento: { tipo: "enum", valores: NIVELES_FACTOR, requerido: true, noNulo: true },
  manejo_desechos: { tipo: "enum", valores: NIVELES_FACTOR, requerido: true, noNulo: true },
  personas_alojadas: { tipo: "entero", min: 0, max: 1000000 },
  observaciones: { tipo: "texto", max: 1000 },
};

function validarRegistro(req, res, next) {
  const { datos, error } = validarCampos(req.body || {}, ESQUEMA_FACTORES);
  if (error) return res.status(400).json({ error });
  req.datos = datos;
  next();
}

function validarPaginacion(req, res, next) {
  const p = leerPaginacion(req.query);
  if (p.error) return res.status(400).json({ error: p.error });
  req.paginacion = p;
  next();
}

// Coordinador: cualquier albergue. Administrador de albergue y brigadista: solo el suyo.
function permitirRegistroRiesgo(req, res, next) {
  const { rol, albergue_id: propio } = req.usuario;
  if (rol === ROLES.COORDINADOR_MUNICIPAL) return next();
  const roles = [ROLES.ADMIN_ALBERGUE, ROLES.BRIGADISTA];
  if (roles.includes(rol) && propio != null && String(propio) === String(req.params.id)) return next();
  res.status(403).json({ error: "Solo puedes registrar factores de riesgo de tu propio albergue" });
}

module.exports = { validarRegistro, validarPaginacion, permitirRegistroRiesgo };
