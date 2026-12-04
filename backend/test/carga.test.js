// Prueba de las funciones puras del script de carga (percentiles).
const test = require("node:test");
const assert = require("node:assert");

test("percentil y resumir (script de carga)", async () => {
  const { percentil, resumir } = await import("../scripts/carga.mjs");
  const orden = [10, 20, 30, 40, 50, 60, 70, 80, 90, 100];
  assert.strictEqual(percentil(orden, 50), 50);
  assert.strictEqual(percentil(orden, 95), 100);
  assert.strictEqual(percentil(orden, 99), 100);
  assert.strictEqual(percentil(orden, 10), 10);
  assert.strictEqual(percentil([], 95), 0);
  const r = resumir(orden.map((ms) => ({ ms })).reverse());
  assert.deepStrictEqual([r.peticiones, r.media, r.p50, r.max], [10, 55, 50, 100]);
  assert.strictEqual(resumir([]).peticiones, 0);
});
