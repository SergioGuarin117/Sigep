// VISTA: presentacion de recomendaciones de recursos.
function centro(tipoIps, idIps, idAlbergue, nombre) {
  return idIps != null
    ? { tipo: "ips", id: Number(idIps), nombre }
    : { tipo: "albergue", id: Number(idAlbergue), nombre };
}

function presentarRecomendacion(r) {
  return {
    id: r.id,
    tipo: r.tipo,
    descripcion: r.descripcion,
    cantidad: r.cantidad,
    origen: centro("ips", r.origen_ips_id, r.origen_albergue_id, r.origen_nombre),
    destino: centro("ips", r.destino_ips_id, r.destino_albergue_id, r.destino_nombre),
    justificacion: r.justificacion,
    estado: r.estado,
    generada_en: r.generada_en,
    decidida_por: r.decidida_por,
    decidida_en: r.decidida_en,
  };
}

module.exports = { presentarRecomendacion };
