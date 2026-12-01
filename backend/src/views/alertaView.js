// VISTA: presentacion de alertas epidemiologicas.
function presentarAlerta(a) {
  return {
    id: a.id,
    albergue_id: a.albergue_id,
    albergue: a.albergue,
    sindrome: a.sindrome,
    nivel: a.nivel,
    estado: a.estado,
    titulo: a.titulo,
    casos_detectados: a.casos_detectados,
    ventana_inicio: a.ventana_inicio,
    ventana_fin: a.ventana_fin,
    riesgo_ia: a.riesgo_ia === null ? null : Number(a.riesgo_ia),
    origen: a.origen,
    detalle: a.detalle,
    creada_por: a.creada_por,
    creada_en: a.creada_en,
    actualizado_en: a.actualizado_en,
  };
}

module.exports = { presentarAlerta };
