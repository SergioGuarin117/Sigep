// CONTROLADOR: matriz demanda vs. capacidad. Leer: coordinador, medico de triage y director de IPS.
const { obtenerMatriz } = require("../services/gestionRecursos");

async function obtener(req, res) {
  try {
    res.json(await obtenerMatriz());
  } catch (error) {
    console.error("Error al calcular la matriz de recursos:", error);
    res.status(500).json({ error: "No se pudo calcular la matriz de recursos" });
  }
}

module.exports = { obtener };
