// CONTROLADOR: reportes y exportaciones (CSV / JSON). Los datos son anonimos: sin nombres, documentos ni telefonos.
const reportesModel = require("../models/reportesModel");
const { aCsv, nombreArchivo, COLUMNAS_CASOS, COLUMNAS_ALERTAS } = require("../services/reportes");
const env = require("../config/env");

function fallo(res, error, texto) {
  console.error(`Error al ${texto}:`, error);
  res.status(500).json({ error: `No se pudo ${texto}` });
}

async function resumen(req, res) {
  try {
    const datos = await reportesModel.resumen({ albergueId: req.albergueId, dias: req.dias, zona: env.ZONA_HORARIA });
    res.json({ alcance: req.albergueId ? "albergue" : "red", ...datos });
  } catch (error) {
    fallo(res, error, "generar el resumen");
  }
}

// Responde la exportacion en el formato pedido (descarga como archivo).
function responder(res, { conjunto, formato, columnas, filas, truncado }) {
  const archivo = nombreArchivo(conjunto, formato);
  res.set("Content-Disposition", `attachment; filename="${archivo}"`);
  res.set("X-Total-Filas", String(filas.length));
  if (truncado) res.set("X-Exportacion-Truncada", "true");
  if (formato === "csv") {
    res.type("text/csv; charset=utf-8");
    return res.send(aCsv(columnas, filas));
  }
  res.json({ conjunto, total: filas.length, truncado, filas });
}

const exportar = (conjunto, columnas, consulta) => async (req, res) => {
  try {
    const filas = await consulta({ albergueId: req.albergueId, ...req.filtrosReporte }, env.ZONA_HORARIA);
    responder(res, {
      conjunto, formato: req.formato, columnas, filas,
      truncado: filas.length >= reportesModel.LIMITE_EXPORTACION,
    });
  } catch (error) {
    fallo(res, error, `exportar ${conjunto}`);
  }
};

module.exports = {
  resumen,
  casos: exportar("casos", COLUMNAS_CASOS, reportesModel.casos),
  alertas: exportar("alertas", COLUMNAS_ALERTAS, reportesModel.alertas),
};
