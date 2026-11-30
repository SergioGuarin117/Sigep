const test = require("node:test");
const assert = require("node:assert");
const { calcularRiesgoAlbergue, hacinamientoPorOcupacion } = require("../src/services/riesgoAlbergue");

const ahora = new Date("2026-11-28T12:00:00Z");
const reg = (a, h, d, cuando = "2026-11-28T10:00:00Z") => ({
  calidad_agua: a, hacinamiento: h, manejo_desechos: d, registrado_en: cuando,
});

test("sin registro => sin_datos", () => {
  assert.strictEqual(calcularRiesgoAlbergue({ registro: null }).nivel, "sin_datos");
});

test("todo bajo => bajo", () => {
  const r = calcularRiesgoAlbergue({ registro: reg("bajo", "bajo", "bajo"), capacidad: 100, personas: 30, ahora });
  assert.strictEqual(r.nivel, "bajo");
  assert.strictEqual(r.puntaje, 0);
});

test("un factor alto => medio", () => {
  const r = calcularRiesgoAlbergue({ registro: reg("alto", "bajo", "bajo"), ahora });
  assert.strictEqual(r.nivel, "medio");
});

test("dos factores altos => alto", () => {
  assert.strictEqual(calcularRiesgoAlbergue({ registro: reg("alto", "alto", "bajo"), ahora }).nivel, "alto");
});

test("puntaje 4 con medios y alto => alto; dos medios => medio", () => {
  assert.strictEqual(calcularRiesgoAlbergue({ registro: reg("medio", "medio", "bajo"), ahora }).nivel, "medio");
  assert.strictEqual(calcularRiesgoAlbergue({ registro: reg("medio", "medio", "alto"), ahora }).nivel, "alto");
});

test("hacinamiento se eleva por ocupacion", () => {
  assert.strictEqual(hacinamientoPorOcupacion(80, 100), "medio");
  assert.strictEqual(hacinamientoPorOcupacion(100, 100), "alto");
  assert.strictEqual(hacinamientoPorOcupacion(10, 0), "bajo");
  const r = calcularRiesgoAlbergue({ registro: reg("bajo", "bajo", "bajo"), capacidad: 100, personas: 105, ahora });
  assert.strictEqual(r.factores.hacinamiento, "alto");
  assert.strictEqual(r.nivel, "medio");
  assert.ok(r.motivos.some((m) => /ocupación/.test(m)));
});

test("registro de mas de 72 h => desactualizado", () => {
  const r = calcularRiesgoAlbergue({ registro: reg("bajo", "bajo", "bajo", "2026-11-24T12:00:00Z"), ahora });
  assert.strictEqual(r.desactualizado, true);
  assert.strictEqual(calcularRiesgoAlbergue({ registro: reg("bajo", "bajo", "bajo"), ahora }).desactualizado, false);
});
