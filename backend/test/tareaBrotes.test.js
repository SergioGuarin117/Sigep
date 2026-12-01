const test = require("node:test");
const assert = require("node:assert");
const { iniciarTareaBrotes, detenerTareaBrotes, estadoTarea, vuelta } = require("../src/services/tareaBrotes");

test("no arranca con intervalo 0 y arranca una sola vez", () => {
  assert.strictEqual(iniciarTareaBrotes({ intervaloMin: 0 }), false);
  assert.strictEqual(iniciarTareaBrotes({ intervaloMin: 60, ejecutar: async () => ({}), esperaInicialMs: 60000 }), true);
  assert.strictEqual(estadoTarea().activa, true);
  assert.strictEqual(iniciarTareaBrotes({ intervaloMin: 60, ejecutar: async () => ({}) }), false);
  detenerTareaBrotes();
  assert.strictEqual(estadoTarea().activa, false);
});

test("una vuelta que falla no lanza y permite la siguiente", async () => {
  const originalError = console.error;
  console.error = () => {};
  let llamadas = 0;
  const ejecutar = async () => { llamadas += 1; if (llamadas === 1) throw new Error("BD caida"); return { disponible: true }; };
  await vuelta(ejecutar);
  await vuelta(ejecutar);
  console.error = originalError;
  assert.strictEqual(llamadas, 2);
});

test("no solapa vueltas", async () => {
  let activas = 0, maximo = 0;
  const lenta = async () => { activas += 1; maximo = Math.max(maximo, activas); await new Promise((r) => setTimeout(r, 50)); activas -= 1; };
  await Promise.all([vuelta(lenta), vuelta(lenta), vuelta(lenta)]);
  assert.strictEqual(maximo, 1);
});
