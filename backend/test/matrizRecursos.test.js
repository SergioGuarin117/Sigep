const test = require("node:test");
const assert = require("node:assert");
const m = require("../src/services/matrizRecursos");

test("claveRecurso ignora tildes, mayusculas y espacios", () => {
  assert.strictEqual(m.claveRecurso("  Enfermería "), "enfermeria");
  assert.strictEqual(m.claveRecurso("Acetaminofén   500 mg"), "acetaminofen 500 mg");
});

test("clasificarDemandaCama: critico UCI, grave urgencias, traslado general", () => {
  assert.strictEqual(m.clasificarDemandaCama({ estado_clinico: "critico", requiere_traslado: false }), "uci");
  assert.strictEqual(m.clasificarDemandaCama({ estado_clinico: "grave", requiere_traslado: true }), "urgencias");
  assert.strictEqual(m.clasificarDemandaCama({ estado_clinico: "observacion", requiere_traslado: true }), "general");
  assert.strictEqual(m.clasificarDemandaCama({ estado_clinico: "estable", requiere_traslado: false }), null);
  assert.strictEqual(m.clasificarDemandaCama(), null);
});

test("reserva de camas: 15 % con minimo 1 y 0 si no hay camas", () => {
  assert.strictEqual(m.reservaCamas(0), 0);
  assert.strictEqual(m.reservaCamas(3), 1);
  assert.strictEqual(m.reservaCamas(20), 3);
});

const hospital = {
  id: 1, nombre: "Hospital Central", nivel_atencion: 3,
  camas: [{ tipo: "general", total: 80, ocupadas: 40 }, { tipo: "uci", total: 10, ocupadas: 9 }, { tipo: "urgencias", total: 20, ocupadas: 14 }],
  inventario: [{ categoria: "medicamento", nombre: "Suero oral", unidad: "sobre", cantidad: 400, stock_minimo: 200 }],
  personal: [{ perfil: "enfermeria", total: 30, disponibles: 20 }],
  demanda: { general: 0, uci: 3, urgencias: 0 },
};
const norte = {
  id: 2, nombre: "Centro Norte", nivel_atencion: 1,
  camas: [{ tipo: "general", total: 15, ocupadas: 5 }],
  inventario: [{ categoria: "medicamento", nombre: "Suero oral", unidad: "sobre", cantidad: 90, stock_minimo: 150 }],
  personal: [{ perfil: "enfermeria", total: 6, disponibles: 0 }],
};

test("la matriz marca deficit cuando la demanda supera las camas libres", () => {
  const r = m.construirMatriz({ ips: [hospital, norte], albergues: [] });
  const uci = r.ips[0].camas.find((c) => c.tipo === "uci");
  assert.deepStrictEqual([uci.libres, uci.demanda, uci.balance, uci.estado], [1, 3, -2, "deficit"]);
  assert.strictEqual(r.ips[0].camas.find((c) => c.tipo === "general").estado, "suficiente");
  assert.strictEqual(r.ips[0].estado, "deficit");
  assert.strictEqual(r.ips[1].estado, "deficit"); // sin personal disponible
  assert.strictEqual(r.ips[1].inventario.items_bajo_minimo, 1);
  assert.strictEqual(r.resumen.ips_en_deficit, 2);
});

test("ajustado cuando queda menos que la reserva y sin_datos cuando no hay nada", () => {
  const ajustada = { id: 3, nombre: "X", camas: [{ tipo: "general", total: 20, ocupadas: 18 }] };
  const r = m.construirMatriz({ ips: [ajustada] });
  assert.strictEqual(r.ips[0].camas[0].estado, "ajustado"); // 2 libres < reserva 3
  assert.strictEqual(r.ips[0].camas[1].estado, "sin_datos");
  assert.strictEqual(r.ips[0].inventario.estado, "sin_datos");
});

test("fila municipal suma capacidad y demanda; el personal pedido sale de las alertas", () => {
  const albergue = { id: 7, nombre: "El Pinar", personas_alojadas: 50, ips_id: 1, distancia_m: 1200, demanda: { uci: 3 }, alertas: { critica: 1, alta: 1 } };
  const r = m.construirMatriz({ ips: [hospital, norte], albergues: [albergue] });
  const uci = r.recursos.find((x) => x.clave === "uci");
  assert.deepStrictEqual([uci.total, uci.libres, uci.demanda], [10, 1, 3]);
  const personal = r.recursos.find((x) => x.tipo === "personal");
  assert.strictEqual(personal.demanda, 3); // 2 por critica + 1 por alta
  assert.strictEqual(r.albergues[0].ips_asignada.nombre, "Hospital Central");
  assert.strictEqual(r.albergues[0].personal_requerido, 3);
  assert.strictEqual(r.resumen.demanda_camas, 3);
});

test("albergue sin IPS cercana queda marcado", () => {
  const r = m.construirMatriz({ ips: [], albergues: [{ id: 1, nombre: "A", ips_id: null }] });
  assert.strictEqual(r.albergues[0].ips_asignada, null);
  assert.strictEqual(r.resumen.albergues_sin_ips, 1);
});

test("derivarNecesidades: faltantes y excedentes de camas, inventario y personal", () => {
  const { necesidades, excedentes } = m.derivarNecesidades({ ips: [hospital, norte], albergues: [] });
  const buscar = (lista, tipo, clave, ips) => lista.find((x) => x.tipo === tipo && x.clave === clave && x.centro.id === ips);

  // UCI del hospital: 1 libre, demanda 3 -> balance -2; para recuperar la reserva (2) faltan 4.
  const uci = buscar(necesidades, "cama", "camas uci", 1);
  assert.deepStrictEqual([uci.faltante, uci.prioridad], [4, 3]);
  // Suero oral del centro norte: 90 de 150.
  assert.deepStrictEqual([buscar(necesidades, "medicamento", "suero oral", 2).faltante, buscar(necesidades, "medicamento", "suero oral", 2).prioridad], [60, 2]);
  // Sin enfermeras libres en el norte: se necesita el 25 % (2 de 6) y es prioridad maxima.
  const enf = buscar(necesidades, "personal", "enfermeria", 2);
  assert.deepStrictEqual([enf.faltante, enf.prioridad], [2, 3]);

  // Excedentes: lo que supera la reserva de camas, 1.5 veces el minimo de inventario o la mitad del personal.
  assert.strictEqual(buscar(excedentes, "cama", "camas generales", 1).disponible, 28);
  assert.strictEqual(buscar(excedentes, "cama", "camas generales", 2).disponible, 7);
  assert.strictEqual(buscar(excedentes, "medicamento", "suero oral", 1).disponible, 100);
  assert.strictEqual(buscar(excedentes, "personal", "enfermeria", 1).disponible, 5);
  assert.strictEqual(buscar(excedentes, "cama", "camas uci", 1), undefined);
});

test("derivarNecesidades: un item sin stock minimo no genera necesidad ni excedente", () => {
  const ips = [{ id: 1, nombre: "A", inventario: [{ categoria: "insumo", nombre: "Gasas", cantidad: 500, stock_minimo: 0 }] }];
  const r = m.derivarNecesidades({ ips });
  assert.deepStrictEqual(r, { necesidades: [], excedentes: [] });
});

test("derivarNecesidades: las alertas activas piden enfermeria para el albergue", () => {
  const { necesidades } = m.derivarNecesidades({
    ips: [],
    albergues: [{ id: 5, nombre: "El Pinar", alertas: { critica: 2, alta: 0 } }, { id: 6, nombre: "La Rivera", alertas: { alta: 1 } }, { id: 7, nombre: "Sin alertas", alertas: {} }],
  });
  assert.strictEqual(necesidades.length, 2);
  const pinar = necesidades.find((n) => n.centro.id === 5);
  assert.deepStrictEqual([pinar.centro.tipo, pinar.clave, pinar.faltante, pinar.prioridad], ["albergue", "enfermeria", 3, 3]); // maximo 3
  assert.deepStrictEqual([necesidades.find((n) => n.centro.id === 6).faltante, necesidades.find((n) => n.centro.id === 6).prioridad], [1, 2]);
});

test("descontarComprometidas resta lo ya aprobado y no deja cantidades vacias", () => {
  const necesidades = [
    { tipo: "medicamento", clave: "suero oral", etiqueta: "Suero oral", centro: { tipo: "ips", id: 2 }, faltante: 60, prioridad: 2 },
    { tipo: "cama", clave: "camas uci", etiqueta: "Camas UCI", centro: { tipo: "ips", id: 1 }, faltante: 2, prioridad: 3 },
  ];
  const excedentes = [
    { tipo: "medicamento", clave: "suero oral", etiqueta: "Suero oral", centro: { tipo: "ips", id: 1 }, disponible: 100 },
  ];
  const aprobadas = [
    { tipo: "medicamento", descripcion: "Suero oral", cantidad: 60, origen: { tipo: "ips", id: 1 }, destino: { tipo: "ips", id: 2 } },
    { tipo: "cama", descripcion: "Camas UCI", cantidad: 1, origen: { tipo: "ips", id: 3 }, destino: { tipo: "ips", id: 1 } },
  ];
  const r = m.descontarComprometidas(necesidades, excedentes, aprobadas);
  assert.deepStrictEqual(r.necesidades.map((n) => [n.clave, n.faltante]), [["camas uci", 1]]);
  assert.deepStrictEqual(r.excedentes.map((e) => e.disponible), [40]);
});

test("filtrarDistancias conserva solo pares de centros involucrados", () => {
  const nec = [{ centro: { tipo: "ips", id: 1 } }];
  const exc = [{ centro: { tipo: "ips", id: 2 } }];
  const filas = [
    { origen_tipo: "ips", origen_id: "2", destino_tipo: "ips", destino_id: "1", metros: 3499.6 },
    { origen_tipo: "ips", origen_id: "9", destino_tipo: "ips", destino_id: "1", metros: 10 },
  ];
  assert.deepStrictEqual(m.filtrarDistancias(filas, nec, exc), [{ origen: { tipo: "ips", id: 2 }, destino: { tipo: "ips", id: 1 }, metros: 3500 }]);
});

test("la matriz entrega las coordenadas (o null) para dibujar el mapa", () => {
  const r = m.construirMatriz({
    ips: [{ ...hospital, latitud: 4.61, longitud: -74.08 }, { id: 9, nombre: "Sin coordenadas" }],
    albergues: [{ id: 1, nombre: "A", latitud: 4.62, longitud: -74.07 }, { id: 2, nombre: "B" }],
  });
  assert.deepStrictEqual([r.ips[0].latitud, r.ips[0].longitud, r.ips[1].latitud], [4.61, -74.08, null]);
  assert.deepStrictEqual([r.albergues[0].latitud, r.albergues[1].longitud], [4.62, null]);
});
