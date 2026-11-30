// VISTA: presentacion de IPS con su capacidad y semaforo.
const { calcularSemaforoIps, resumirCamas } = require("../services/semaforoIps");

function datosIps(i) {
  return {
    id: i.id,
    nombre: i.nombre,
    nit: i.nit,
    nivel_atencion: i.nivel_atencion,
    direccion: i.direccion,
    latitud: i.latitud,
    longitud: i.longitud,
    activo: i.activo,
  };
}

const camaVista = (c) => ({
  id: c.id, tipo: c.tipo, total: c.total, ocupadas: c.ocupadas,
  disponibles: c.total - c.ocupadas,
  ocupacion_porcentaje: c.total > 0 ? Math.round((c.ocupadas * 100) / c.total) : null,
  actualizado_en: c.actualizado_en,
});

const inventarioVista = (i) => ({
  id: i.id, categoria: i.categoria, nombre: i.nombre, unidad: i.unidad,
  cantidad: i.cantidad, stock_minimo: i.stock_minimo,
  bajo_minimo: i.cantidad < i.stock_minimo, actualizado_en: i.actualizado_en,
});

const personalVista = (p) => ({
  id: p.id, perfil: p.perfil, total: p.total, disponibles: p.disponibles,
  actualizado_en: p.actualizado_en,
});

/** Version corta para listados. */
function presentarResumenIps(ips, capacidad) {
  const { camas, inventario, personal } = capacidad;
  return {
    ...datosIps(ips),
    camas: resumirCamas(camas),
    inventario_bajo_minimo: inventario.filter((i) => i.cantidad < i.stock_minimo).length,
    personal: {
      total: personal.reduce((a, p) => a + p.total, 0),
      disponibles: personal.reduce((a, p) => a + p.disponibles, 0),
    },
    semaforo: calcularSemaforoIps(capacidad),
  };
}

/** Version completa (detalle). */
function presentarDetalleIps(ips, capacidad) {
  return {
    ...datosIps(ips),
    camas: capacidad.camas.map(camaVista),
    resumen_camas: resumirCamas(capacidad.camas),
    inventario: capacidad.inventario.map(inventarioVista),
    personal: capacidad.personal.map(personalVista),
    semaforo: calcularSemaforoIps(capacidad),
  };
}

module.exports = { presentarResumenIps, presentarDetalleIps, camaVista, inventarioVista, personalVista, datosIps };
