// CONTROLADOR: consulta de la bitacora de accesos (solo coordinador municipal).
const auditoriaModel = require("../models/auditoriaModel");
const { ZONA_HORARIA } = require("../config/env");

async function listar(req, res) {
  try {
    const { limite, desplazamiento, ...filtros } = req.filtrosAuditoria;
    const { total, filas } = await auditoriaModel.listar({ ...filtros, limite, desplazamiento }, ZONA_HORARIA);
    res.json({ total, limite, desplazamiento, registros: filas });
  } catch (error) {
    console.error("Error al consultar la auditoría:", error);
    res.status(500).json({ error: "No se pudo consultar la auditoría" });
  }
}

async function resumen(req, res) {
  try {
    const usuarios = await auditoriaModel.resumenPorUsuario(req.dias);
    res.json({ dias: req.dias, usuarios });
  } catch (error) {
    console.error("Error al resumir la auditoría:", error);
    res.status(500).json({ error: "No se pudo resumir la auditoría" });
  }
}

module.exports = { listar, resumen };
