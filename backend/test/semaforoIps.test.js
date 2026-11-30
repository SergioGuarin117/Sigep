const test = require("node:test");
const assert = require("node:assert");
const { calcularSemaforoIps, resumirCamas } = require("../src/services/semaforoIps");

test("sin datos devuelve nivel null", () => {
  assert.strictEqual(calcularSemaforoIps({}).nivel, null);
});

test("verde cuando todo esta holgado", () => {
  const r = calcularSemaforoIps({
    camas: [{ tipo: "general", total: 100, ocupadas: 40 }],
    inventario: [{ nombre: "x", cantidad: 10, stock_minimo: 5 }],
    personal: [{ perfil: "medico", total: 10, disponibles: 6 }],
  });
  assert.strictEqual(r.nivel, "verde");
  assert.deepStrictEqual(r.motivos, []);
});

test("amarillo por ocupacion >=75%", () => {
  const r = calcularSemaforoIps({ camas: [{ tipo: "general", total: 80, ocupadas: 62 }] });
  assert.strictEqual(r.nivel, "amarillo");
});

test("rojo por ocupacion >=90% (UCI 9/10)", () => {
  const r = calcularSemaforoIps({ camas: [{ tipo: "uci", total: 10, ocupadas: 9 }] });
  assert.strictEqual(r.nivel, "rojo");
  assert.match(r.motivos[0], /UCI al 90%/);
});

test("rojo si UCI llena aunque sea total chico", () => {
  const r = calcularSemaforoIps({ camas: [{ tipo: "urgencias", total: 2, ocupadas: 2 }] });
  assert.strictEqual(r.nivel, "rojo");
});

test("amarillo por inventario bajo el minimo", () => {
  const r = calcularSemaforoIps({
    camas: [{ tipo: "general", total: 15, ocupadas: 5 }],
    inventario: [{ nombre: "Suero oral", cantidad: 90, stock_minimo: 150 }],
  });
  assert.strictEqual(r.nivel, "amarillo");
  assert.match(r.motivos[0], /Suero oral/);
});

test("personal: 0 disponibles es rojo, <25% amarillo", () => {
  assert.strictEqual(calcularSemaforoIps({ personal: [{ perfil: "medico", total: 5, disponibles: 0 }] }).nivel, "rojo");
  assert.strictEqual(calcularSemaforoIps({ personal: [{ perfil: "medico", total: 12, disponibles: 2 }] }).nivel, "amarillo");
});

test("resumirCamas suma tipos", () => {
  const r = resumirCamas([{ total: 80, ocupadas: 62 }, { total: 10, ocupadas: 9 }]);
  assert.deepStrictEqual(r, { total: 90, ocupadas: 71, disponibles: 19, ocupacion_porcentaje: 79 });
  assert.strictEqual(resumirCamas([]).ocupacion_porcentaje, null);
});
