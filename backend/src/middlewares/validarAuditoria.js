// MIDDLEWARES: filtros de las rutas /api/auditoria.
const { ACCIONES } = require("../models/auditoriaModel");
const { leerPaginacion, esFecha } = require("./validacion");

const ENTIDAD = /^[a-z_]{1,60}$/;

function entero(valor, nombre) {
  const n = Number(valor);
  return Number.isInteger(n) && n > 0 ? { valor: n } : { error: `${nombre} debe ser un entero positivo` };
}

function validarFiltros(req, res, next) {
  const pag = leerPaginacion(req.query);
  if (pag.error) return res.status(400).json({ error: pag.error });

  const filtros = { limite: pag.limite, desplazamiento: pag.desplazamiento };
  for (const [query, campo] of [["usuario_id", "usuarioId"], ["entidad_id", "entidadId"]]) {
    if (req.query[query] === undefined) continue;
    const r = entero(req.query[query], query);
    if (r.error) return res.status(400).json({ error: r.error });
    filtros[campo] = r.valor;
  }
  if (req.query.accion !== undefined) {
    if (!ACCIONES.includes(req.query.accion)) {
      return res.status(400).json({ error: `accion debe ser: ${ACCIONES.join(", ")}` });
    }
    filtros.accion = req.query.accion;
  }
  if (req.query.entidad !== undefined) {
    if (typeof req.query.entidad !== "string" || !ENTIDAD.test(req.query.entidad)) {
      return res.status(400).json({ error: "entidad no es válida" });
    }
    filtros.entidad = req.query.entidad;
  }
  for (const campo of ["desde", "hasta"]) {
    const valor = req.query[campo];
    if (valor === undefined) continue;
    if (!esFecha(valor)) return res.status(400).json({ error: `${campo} debe tener el formato AAAA-MM-DD` });
    filtros[campo] = valor;
  }
  if (filtros.desde && filtros.hasta && filtros.desde > filtros.hasta) {
    return res.status(400).json({ error: "desde no puede ser posterior a hasta" });
  }
  req.filtrosAuditoria = filtros;
  next();
}

function validarResumen(req, res, next) {
  let dias = 7;
  if (req.query.dias !== undefined) {
    dias = Number(req.query.dias);
    if (!Number.isInteger(dias) || dias < 1 || dias > 365) {
      return res.status(400).json({ error: "dias debe estar entre 1 y 365" });
    }
  }
  req.dias = dias;
  next();
}

module.exports = { validarFiltros, validarResumen };
