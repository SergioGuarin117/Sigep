// VISTA: factores de riesgo y riesgo calculado de albergues.
function presentarRegistro(f) {
  return {
    id: f.id,
    albergue_id: f.albergue_id,
    calidad_agua: f.calidad_agua,
    hacinamiento: f.hacinamiento,
    manejo_desechos: f.manejo_desechos,
    personas_alojadas: f.personas_alojadas,
    observaciones: f.observaciones,
    registrado_por: f.registrado_por,
    registrado_por_nombre: f.registrado_por_nombre,
    registrado_en: f.registrado_en,
  };
}

function presentarRiesgo(albergue, registro, riesgo) {
  return {
    albergue_id: albergue.id,
    albergue: albergue.nombre,
    ...riesgo,
    ultimo_registro: registro ? presentarRegistro(registro) : null,
  };
}

module.exports = { presentarRegistro, presentarRiesgo };
