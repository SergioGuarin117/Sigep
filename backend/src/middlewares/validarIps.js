// MIDDLEWARES: validan filtros, cuerpos y permisos de las rutas /api/ips.
const { validarCampos, leerBooleanoQuery } = require("./validacion");
const { ROLES } = require("../constants/roles");

const ESQUEMA_IPS = {
  nombre: { tipo: "texto", max: 160, requerido: true },
  nit: { tipo: "texto", max: 20 },
  nivel_atencion: { tipo: "entero", min: 1, max: 4 },
  direccion: { tipo: "texto", max: 255 },
  latitud: { tipo: "numero", min: -90, max: 90 },
  longitud: { tipo: "numero", min: -180, max: 180 },
  activo: { tipo: "booleano", noNulo: true },
};

const ESQUEMA_CAMA = {
  tipo: { tipo: "enum", valores: ["general", "uci", "urgencias"], requerido: true },
  total: { tipo: "entero", min: 0, max: 100000, requerido: true, noNulo: true },
  ocupadas: { tipo: "entero", min: 0, max: 100000, requerido: true, noNulo: true },
};

const ESQUEMA_INVENTARIO = {
  categoria: { tipo: "enum", valores: ["medicamento", "insumo"], requerido: true },
  nombre: { tipo: "texto", max: 160, requerido: true },
  unidad: { tipo: "texto", max: 30 },
  cantidad: { tipo: "entero", min: 0, max: 100000000, requerido: true, noNulo: true },
  stock_minimo: { tipo: "entero", min: 0, max: 100000000, noNulo: true },
};

const ESQUEMA_PERSONAL = {
  perfil: { tipo: "texto", max: 60, requerido: true },
  total: { tipo: "entero", min: 0, max: 100000, requerido: true, noNulo: true },
  disponibles: { tipo: "entero", min: 0, max: 100000, requerido: true, noNulo: true },
};

function validarFiltros(req, res, next) {
  const { valor: activo, error } = leerBooleanoQuery(req.query.activo, "activo");
  if (error) return res.status(400).json({ error });
  const texto = typeof req.query.q === "string" ? req.query.q.trim().slice(0, 100) : "";
  req.filtros = { activo, texto: texto || undefined };
  next();
}

function validarUbicacion(datos) {
  const hayLat = "latitud" in datos;
  const hayLon = "longitud" in datos;
  if (hayLat !== hayLon) return "latitud y longitud deben enviarse juntas";
  if (hayLat && (datos.latitud === null) !== (datos.longitud === null)) {
    return "latitud y longitud deben ser ambas números o ambas null";
  }
  return null;
}

function armarValidadorIps(parcial) {
  return (req, res, next) => {
    const { datos, error } = validarCampos(req.body || {}, ESQUEMA_IPS, { parcial });
    const errorUbicacion = datos && validarUbicacion(datos);
    if (error || errorUbicacion) return res.status(400).json({ error: error || errorUbicacion });
    if (parcial && Object.keys(datos).length === 0) {
      return res.status(400).json({ error: "Indica al menos un campo a modificar" });
    }
    if (!parcial && datos.activo === undefined) delete datos.activo;
    req.datos = datos;
    next();
  };
}

// Valida con el esquema y comprueba una regla cruzada (parte <= total).
function armarValidadorCapacidad(esquema, parteCampo, mensaje) {
  return (req, res, next) => {
    const { datos, error } = validarCampos(req.body || {}, esquema);
    if (error) return res.status(400).json({ error });
    if (datos[parteCampo] > datos.total) return res.status(400).json({ error: mensaje });
    if (datos.stock_minimo === undefined || datos.stock_minimo === null) {
      if ("stock_minimo" in esquema) datos.stock_minimo = 0;
    }
    req.datos = datos;
    next();
  };
}

const validarCama = armarValidadorCapacidad(ESQUEMA_CAMA, "ocupadas", "ocupadas no puede superar total");
const validarPersonal = armarValidadorCapacidad(ESQUEMA_PERSONAL, "disponibles", "disponibles no puede superar total");
const validarInventario = armarValidadorCapacidad(ESQUEMA_INVENTARIO, "_", "");

// El coordinador edita cualquier IPS; el director de IPS solo la suya.
function permitirEdicionIps(req, res, next) {
  const { rol, ips_id: propia } = req.usuario;
  if (rol === ROLES.COORDINADOR_MUNICIPAL) return next();
  if (rol === ROLES.DIRECTOR_IPS && propia != null && String(propia) === String(req.params.id)) {
    return next();
  }
  res.status(403).json({ error: "Solo puedes modificar la capacidad de tu propia IPS" });
}

module.exports = {
  validarFiltros,
  validarCreacion: armarValidadorIps(false),
  validarCambios: armarValidadorIps(true),
  validarCama,
  validarInventario,
  validarPersonal,
  permitirEdicionIps,
};
