// MIDDLEWARES: filtros, cuerpos y permisos de las rutas /api/alertas.
const { validarCampos, leerPaginacion, leerBooleanoQuery } = require("./validacion");
const { ROLES } = require("../constants/roles");

const SINDROMES = ["febril", "gastrointestinal", "respiratorio", "trauma", "otro"];
const NIVELES = ["moderada", "alta", "critica"];
const ESTADOS = ["evaluacion", "seguimiento", "intervencion", "resuelta"];
const ORIGENES = ["ia", "manual"];

const ESQUEMA_CREAR = {
  sindrome: { tipo: "enum", valores: SINDROMES, requerido: true },
  nivel: { tipo: "enum", valores: NIVELES, requerido: true },
  titulo: { tipo: "texto", max: 200, requerido: true },
  albergue_id: { tipo: "entero", min: 1 },
  casos_detectados: { tipo: "entero", min: 0, max: 100000, noNulo: true },
  descripcion: { tipo: "texto", max: 1000 },
};

const ESQUEMA_ESTADO = {
  estado: { tipo: "enum", valores: ESTADOS, requerido: true },
  nota: { tipo: "texto", max: 500 },
};

function validarFiltros(req, res, next) {
  const p = leerPaginacion(req.query);
  if (p.error) return res.status(400).json({ error: p.error });
  const filtros = {};
  for (const [campo, valores] of [["estado", ESTADOS], ["nivel", NIVELES], ["sindrome", SINDROMES], ["origen", ORIGENES]]) {
    const valor = req.query[campo];
    if (valor === undefined) continue;
    if (!valores.includes(valor)) return res.status(400).json({ error: `${campo} debe ser: ${valores.join(", ")}` });
    filtros[campo] = valor;
  }
  if (req.query.albergue_id !== undefined) {
    const id = Number(req.query.albergue_id);
    if (!Number.isInteger(id) || id < 1) return res.status(400).json({ error: "albergue_id debe ser un entero positivo" });
    filtros.albergueId = id;
  }
  const { valor: activas, error } = leerBooleanoQuery(req.query.activas, "activas");
  if (error) return res.status(400).json({ error });
  filtros.activas = activas;
  req.filtros = filtros;
  req.paginacion = p;
  next();
}

// Coordinador y medico: cualquier alerta. Administrador de albergue y brigadista: solo las de su albergue.
function validarCreacion(req, res, next) {
  const { datos, error } = validarCampos(req.body || {}, ESQUEMA_CREAR);
  if (error) return res.status(400).json({ error });
  const { rol, albergue_id: propio } = req.usuario;
  const ligados = [ROLES.ADMIN_ALBERGUE, ROLES.BRIGADISTA];
  if (ligados.includes(rol)) {
    if (propio == null || datos.albergue_id !== Number(propio)) {
      return res.status(403).json({ error: "Solo puedes crear alertas de tu propio albergue" });
    }
  } else if (![ROLES.COORDINADOR_MUNICIPAL, ROLES.MEDICO_TRIAGE].includes(rol)) {
    return res.status(403).json({ error: "Tu rol no puede crear alertas" });
  }
  req.datos = datos;
  next();
}

function validarCambioEstado(req, res, next) {
  const { datos, error } = validarCampos(req.body || {}, ESQUEMA_ESTADO);
  if (error) return res.status(400).json({ error });
  req.datos = datos;
  next();
}

// Quien puede cambiar el estado de una alerta ya cargada (se llama desde el controlador).
function permisoSobreAlerta(usuario, alerta, nuevoEstado) {
  const { rol, albergue_id: propio } = usuario;
  const gestor =
    rol === ROLES.COORDINADOR_MUNICIPAL ||
    rol === ROLES.MEDICO_TRIAGE ||
    (rol === ROLES.ADMIN_ALBERGUE && propio != null && Number(propio) === Number(alerta.albergue_id));
  if (!gestor) return "Tu rol no puede cambiar el estado de esta alerta";
  if (alerta.estado === "resuelta" && nuevoEstado !== "resuelta" && rol !== ROLES.COORDINADOR_MUNICIPAL) {
    return "Solo el coordinador puede reabrir una alerta resuelta";
  }
  return null;
}

module.exports = {
  SINDROMES, NIVELES, ESTADOS, ORIGENES,
  validarFiltros, validarCreacion, validarCambioEstado, permisoSobreAlerta,
};
