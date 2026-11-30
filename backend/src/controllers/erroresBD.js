// Traduce errores de PostgreSQL frecuentes a respuestas HTTP claras.
const VIOLACION_UNICA = "23505";
const VIOLACION_FK = "23503";
const VIOLACION_CHECK = "23514";

/**
 * Responde si el error es de unicidad (409), de referencia inexistente (400) o de restriccion CHECK (400).
 * Devuelve true si ya respondio; false si el error debe tratarse como 500.
 */
function responderErrorBD(error, res, { unica, referencia, restriccion }) {
  if (error.code === VIOLACION_UNICA && unica) {
    res.status(409).json({ error: unica });
    return true;
  }
  if (error.code === VIOLACION_FK && referencia) {
    res.status(400).json({ error: referencia });
    return true;
  }
  if (error.code === VIOLACION_CHECK && restriccion) {
    res.status(400).json({ error: restriccion });
    return true;
  }
  return false;
}

module.exports = { responderErrorBD };
