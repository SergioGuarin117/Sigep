// MIDDLEWARES: filtros y cuerpos de las rutas /api/recomendaciones.
const { validarCampos, leerPaginacion } = require("./validacion");

const ESTADOS = ["sugerida", "aprobada", "rechazada", "ejecutada"];
const DECISIONES = ["aprobada", "rechazada", "ejecutada"];

// Desde que estados se puede llegar a cada decision.
const PREVIOS = Object.freeze({
  aprobada: ["sugerida"],
  rechazada: ["sugerida", "aprobada"],
  ejecutada: ["aprobada"],
});

function validarFiltros(req, res, next) {
  const p = leerPaginacion(req.query);
  if (p.error) return res.status(400).json({ error: p.error });
  const filtros = {};
  if (req.query.estado !== undefined) {
    if (!ESTADOS.includes(req.query.estado)) return res.status(400).json({ error: `estado debe ser: ${ESTADOS.join(", ")}` });
    filtros.estado = req.query.estado;
  }
  req.filtros = filtros;
  req.paginacion = p;
  next();
}

function validarDecision(req, res, next) {
  const { datos, error } = validarCampos(req.body || {}, { estado: { tipo: "enum", valores: DECISIONES, requerido: true } });
  if (error) return res.status(400).json({ error });
  req.datos = datos;
  next();
}

module.exports = { ESTADOS, DECISIONES, PREVIOS, validarFiltros, validarDecision };
