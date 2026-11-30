// SERVICIO PURO: semaforo de capacidad de una IPS a partir de camas,
// inventario y personal. No toca BD ni HTTP (se prueba con test/semaforoIps.test.js).
const UMBRAL_ROJO = 0.9;
const UMBRAL_AMARILLO = 0.75;
const TIPOS_CRITICOS = ["uci", "urgencias"];
const ETIQUETA_CAMA = { general: "general", uci: "UCI", urgencias: "urgencias" };

function porcentaje(ocupadas, total) {
  return total > 0 ? Math.round((ocupadas / total) * 100) : null;
}

/**
 * @param {{camas?: {tipo,total,ocupadas}[], inventario?: {nombre,cantidad,stock_minimo}[],
 *          personal?: {perfil,total,disponibles}[]}} datos
 * @returns {{nivel: "verde"|"amarillo"|"rojo"|null, motivos: string[]}}
 *   nivel null = sin datos suficientes.
 */
function calcularSemaforoIps({ camas = [], inventario = [], personal = [] } = {}) {
  if (!camas.length && !inventario.length && !personal.length) {
    return { nivel: null, motivos: ["Sin datos de capacidad registrados"] };
  }

  const rojos = [];
  const amarillos = [];

  for (const c of camas) {
    if (c.total <= 0) continue;
    const etiqueta = ETIQUETA_CAMA[c.tipo] || c.tipo;
    const ratio = c.ocupadas / c.total;
    const pct = porcentaje(c.ocupadas, c.total);
    if (ratio >= UMBRAL_ROJO || (TIPOS_CRITICOS.includes(c.tipo) && c.ocupadas >= c.total)) {
      rojos.push(`Camas ${etiqueta} al ${pct}% de ocupación`);
    } else if (ratio >= UMBRAL_AMARILLO) {
      amarillos.push(`Camas ${etiqueta} al ${pct}% de ocupación`);
    }
  }

  const bajos = inventario.filter((i) => i.cantidad < i.stock_minimo);
  if (bajos.length) {
    amarillos.push(
      `${bajos.length} ítem(s) de inventario bajo el mínimo: ${bajos.map((i) => i.nombre).join(", ")}`
    );
  }

  for (const p of personal) {
    if (p.total <= 0) continue;
    const libre = p.disponibles / p.total;
    if (p.disponibles === 0) {
      rojos.push(`Sin personal disponible (${p.perfil})`);
    } else if (libre < 0.25) {
      amarillos.push(`Poco personal disponible (${p.perfil}: ${p.disponibles} de ${p.total})`);
    }
  }

  if (rojos.length) return { nivel: "rojo", motivos: [...rojos, ...amarillos] };
  if (amarillos.length) return { nivel: "amarillo", motivos: amarillos };
  return { nivel: "verde", motivos: [] };
}

/** Totales de camas: { total, ocupadas, disponibles, ocupacion_porcentaje }. */
function resumirCamas(camas = []) {
  const total = camas.reduce((a, c) => a + c.total, 0);
  const ocupadas = camas.reduce((a, c) => a + c.ocupadas, 0);
  return { total, ocupadas, disponibles: total - ocupadas, ocupacion_porcentaje: porcentaje(ocupadas, total) };
}

module.exports = { calcularSemaforoIps, resumirCamas, porcentaje, UMBRAL_ROJO, UMBRAL_AMARILLO };
