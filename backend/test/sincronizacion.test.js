const test = require("node:test");
const assert = require("node:assert");
const { claveIdempotencia, esChoqueDeClave } = require("../src/middlewares/idempotencia");
const { leerEvaluadoEn } = require("../src/middlewares/validarTriage");

function correr(headers) {
  const req = { headers };
  const res = { codigo: null, cuerpo: null, status(c) { this.codigo = c; return this; }, json(b) { this.cuerpo = b; return this; } };
  let siguio = false;
  claveIdempotencia(req, res, () => { siguio = true; });
  return { req, res, siguio };
}

test("Idempotency-Key: ausente, valida (se normaliza) o invalida", () => {
  let o = correr({});
  assert.ok(o.siguio);
  assert.strictEqual(o.req.claveCliente, null);
  const uuid = "3F2504E0-4F89-41D3-9A0C-0305E82C3301";
  o = correr({ "idempotency-key": uuid });
  assert.ok(o.siguio);
  assert.strictEqual(o.req.claveCliente, uuid.toLowerCase());
  for (const malo of ["", "abc", "3f2504e0-4f89-41d3-9a0c-0305e82c330", "3f2504e0-4f89-61d3-ca0c-0305e82c3301", "'; DROP TABLE x;--"]) {
    o = correr({ "idempotency-key": malo });
    assert.strictEqual(o.res.codigo, 400, malo);
    assert.ok(!o.siguio);
  }
});

test("esChoqueDeClave reconoce solo el indice esperado", () => {
  assert.ok(esChoqueDeClave({ code: "23505", constraint: "ux_x" }, "ux_x"));
  assert.ok(esChoqueDeClave({ code: "23505", message: 'duplicate key value violates unique constraint "ux_x"' }, "ux_x"));
  assert.ok(!esChoqueDeClave({ code: "23505", constraint: "otro" }, "ux_x"));
  assert.ok(!esChoqueDeClave({ code: "23503", constraint: "ux_x" }, "ux_x"));
  assert.ok(!esChoqueDeClave(null, "ux_x"));
});

test("evaluado_en: formato, futuro y antigüedad", () => {
  const ahora = Date.parse("2026-12-03T15:00:00Z");
  assert.strictEqual(leerEvaluadoEn("2026-12-03T10:00:00-05:00", ahora).valor, "2026-12-03T15:00:00.000Z");
  // reloj adelantado hasta 24 h: se recorta a "ahora"; mas alla se rechaza
  assert.strictEqual(leerEvaluadoEn("2026-12-03T16:30:00Z", ahora).valor, "2026-12-03T15:00:00.000Z");
  assert.match(leerEvaluadoEn("2026-12-04T15:06:00Z", ahora).error, /futuro/);
  assert.ok(leerEvaluadoEn("2026-11-03T15:00:00Z", ahora).valor);
  assert.match(leerEvaluadoEn("2026-10-01T00:00:00Z", ahora).error, /30 días/);
  for (const malo of ["ayer", 123, null, "2026-12-03", "2026-13-45T10:00:00Z"]) {
    assert.ok(leerEvaluadoEn(malo, ahora).error, String(malo));
  }
});
