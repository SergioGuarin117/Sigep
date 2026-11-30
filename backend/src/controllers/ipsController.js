// CONTROLADOR: IPS. Leer: cualquier sesion. Crear/editar IPS: coordinador.
// Actualizar capacidad: coordinador o director de la propia IPS.
const ipsModel = require("../models/ipsModel");
const {
  presentarResumenIps, presentarDetalleIps, camaVista, inventarioVista, personalVista, datosIps,
} = require("../views/ipsView");
const { responderErrorBD } = require("./erroresBD");

const MENSAJES_BD = {
  unica: "Ya existe un registro con esos datos",
  restriccion: "Los valores no cumplen las restricciones (ocupadas/disponibles no pueden superar el total)",
};

function fallo(res, error, texto, mensajes = MENSAJES_BD) {
  if (responderErrorBD(error, res, mensajes)) return;
  console.error(`Error: ${texto}`, error);
  res.status(500).json({ error: `No se pudo ${texto}` });
}

async function listar(req, res) {
  try {
    const ips = await ipsModel.listar(req.filtros);
    const capacidad = await ipsModel.capacidadDe(ips.map((i) => i.id));
    const lista = ips.map((i) => presentarResumenIps(i, capacidad.get(String(i.id))));
    res.json({ total: lista.length, ips: lista });
  } catch (error) {
    fallo(res, error, "listar las IPS");
  }
}

async function obtener(req, res) {
  try {
    const ips = await ipsModel.buscarPorId(req.params.id);
    if (!ips) return res.status(404).json({ error: "IPS no encontrada" });
    const capacidad = await ipsModel.capacidadDe([ips.id]);
    res.json({ ips: presentarDetalleIps(ips, capacidad.get(String(ips.id))) });
  } catch (error) {
    fallo(res, error, "consultar la IPS");
  }
}

async function crear(req, res) {
  try {
    const ips = await ipsModel.crear(req.datos);
    res.status(201).json({ mensaje: "IPS creada", ips: datosIps(ips) });
  } catch (error) {
    fallo(res, error, "crear la IPS", { unica: "Ya existe una IPS con ese nombre" });
  }
}

async function actualizar(req, res) {
  try {
    const ips = await ipsModel.actualizar(req.params.id, req.datos);
    if (!ips) return res.status(404).json({ error: "IPS no encontrada" });
    res.json({ mensaje: "IPS actualizada", ips: datosIps(ips) });
  } catch (error) {
    fallo(res, error, "actualizar la IPS", { unica: "Ya existe una IPS con ese nombre" });
  }
}

// Fabrica de upserts: guarda, y si la IPS no existe (FK) responde 404.
function guardar(funcion, vista, clave, texto) {
  return async (req, res) => {
    try {
      const fila = await funcion(req.params.id, req.datos);
      res.json({ mensaje: `${texto} guardado`, [clave]: vista(fila) });
    } catch (error) {
      if (error.code === "23503") return res.status(404).json({ error: "IPS no encontrada" });
      fallo(res, error, `guardar ${texto}`);
    }
  };
}

function eliminar(funcion, texto) {
  return async (req, res) => {
    try {
      const borrado = await funcion(req.params.id, req.params.itemId);
      if (!borrado) return res.status(404).json({ error: `${texto} no encontrado` });
      res.json({ mensaje: `${texto} eliminado` });
    } catch (error) {
      fallo(res, error, `eliminar ${texto}`);
    }
  };
}

module.exports = {
  listar, obtener, crear, actualizar,
  guardarCama: guardar(ipsModel.guardarCama, camaVista, "cama", "Registro de camas"),
  guardarInventario: guardar(ipsModel.guardarInventario, inventarioVista, "item", "Ítem de inventario"),
  guardarPersonal: guardar(ipsModel.guardarPersonal, personalVista, "personal", "Registro de personal"),
  eliminarInventario: eliminar(ipsModel.eliminarInventario, "Ítem de inventario"),
  eliminarPersonal: eliminar(ipsModel.eliminarPersonal, "Registro de personal"),
};
