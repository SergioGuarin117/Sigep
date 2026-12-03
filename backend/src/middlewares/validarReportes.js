// MIDDLEWARES: permisos y filtros de las rutas /api/reportes.
//   Coordinador: toda la red. Administrador de albergue: solo su albergue. Director de IPS: solo resumen y alertas (sin casos).
const { ROLES } = require("../constants/roles");
const { esFecha } = require("./validacion");
const { FORMATOS } = require("../services/reportes");

const DIAS_MAXIMOS = 90;
const DIAS_POR_DEFECTO = 7;

// Define a que conjuntos puede acceder cada rol.
const ACCESO = Object.freeze({
  resumen: [ROLES.COORDINADOR_MUNICIPAL, ROLES.ADMIN_ALBERGUE, ROLES.DIRECTOR_IPS],
  alertas: [ROLES.COORDINADOR_MUNICIPAL, ROLES.ADMIN_ALBERGUE, ROLES.DIRECTOR_IPS],
  casos: [ROLES.COORDINADOR_MUNICIPAL, ROLES.ADMIN_ALBERGUE],
});

function permisoReporte(conjunto) {
  return (req, res, next) => {
    const { rol, albergue_id: albergue } = req.usuario;
    if (!ACCESO[conjunto].includes(rol)) {
      return res.status(403).json({ error: "Tu rol no puede consultar este reporte" });
    }
    if (rol === ROLES.ADMIN_ALBERGUE) {
      if (albergue == null) return res.status(403).json({ error: "Tu usuario no tiene un albergue asignado" });
      req.albergueId = Number(albergue); // solo ve lo suyo
    } else {
      req.albergueId = null; // toda la red
    }
    next();
  };
}

function validarResumen(req, res, next) {
  let dias = DIAS_POR_DEFECTO;
  if (req.query.dias !== undefined) {
    dias = Number(req.query.dias);
    if (!Number.isInteger(dias) || dias < 1 || dias > DIAS_MAXIMOS) {
      return res.status(400).json({ error: `dias debe estar entre 1 y ${DIAS_MAXIMOS}` });
    }
  }
  req.dias = dias;
  next();
}

function validarExportacion(req, res, next) {
  const formato = req.query.formato === undefined ? "json" : req.query.formato;
  if (!FORMATOS.includes(formato)) {
    return res.status(400).json({ error: `formato debe ser: ${FORMATOS.join(", ")}` });
  }
  const filtros = {};
  for (const campo of ["desde", "hasta"]) {
    const valor = req.query[campo];
    if (valor === undefined) continue;
    if (!esFecha(valor)) return res.status(400).json({ error: `${campo} debe tener el formato AAAA-MM-DD` });
    filtros[campo] = valor;
  }
  if (filtros.desde && filtros.hasta && filtros.desde > filtros.hasta) {
    return res.status(400).json({ error: "desde no puede ser posterior a hasta" });
  }
  req.formato = formato;
  req.filtrosReporte = filtros;
  next();
}

module.exports = { ACCESO, DIAS_MAXIMOS, DIAS_POR_DEFECTO, permisoReporte, validarResumen, validarExportacion };
