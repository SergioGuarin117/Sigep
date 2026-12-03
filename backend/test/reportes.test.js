const test = require("node:test");
const assert = require("node:assert");
const r = require("../src/services/reportes");
const v = require("../src/middlewares/validarReportes");

test("aCsv: BOM, CRLF, comillas y separadores escapados", () => {
  const csv = r.aCsv(
    [{ clave: "a", titulo: "a" }, { clave: "b", titulo: "b" }],
    [{ a: 'dice "hola"', b: "x,y" }, { a: "linea1\nlinea2", b: null }]
  );
  assert.ok(csv.startsWith("﻿"));
  assert.strictEqual(csv, '﻿a,b\r\n"dice ""hola""","x,y"\r\n"linea1\nlinea2",\r\n');
});

test("aCsv: neutraliza formulas pero deja pasar numeros negativos", () => {
  assert.strictEqual(r.celdaCsv("=SUMA(A1)"), "'=SUMA(A1)");
  assert.strictEqual(r.celdaCsv("@cmd"), "'@cmd");
  assert.strictEqual(r.celdaCsv("+57300"), "'+57300");
  assert.strictEqual(r.celdaCsv(-3), "-3");
  assert.strictEqual(r.celdaCsv(true), "true");
  assert.strictEqual(r.celdaCsv(undefined), "");
});

test("edadEnAnios: cumplidos, null si falta o es futura", () => {
  const ahora = new Date("2026-12-03T10:00:00Z");
  assert.strictEqual(r.edadEnAnios("2000-12-03", ahora), 26);
  assert.strictEqual(r.edadEnAnios("2000-12-04", ahora), 25);
  assert.strictEqual(r.edadEnAnios(new Date("2020-01-15T00:00:00Z").toISOString(), ahora), 6);
  assert.strictEqual(r.edadEnAnios(null, ahora), null);
  assert.strictEqual(r.edadEnAnios("2030-01-01", ahora), null);
  assert.strictEqual(r.edadEnAnios("basura", ahora), null);
});

test("rangoUltimosDias y serieDiaria rellenan los dias sin casos", () => {
  assert.deepStrictEqual(r.rangoUltimosDias("2026-12-03", 7), { desde: "2026-11-27", hasta: "2026-12-03" });
  assert.deepStrictEqual(r.rangoUltimosDias("2026-03-01", 2), { desde: "2026-02-28", hasta: "2026-03-01" });
  const s = r.serieDiaria("2026-11-30", "2026-12-02", [{ dia: "2026-12-01", casos: 4 }]);
  assert.deepStrictEqual(s, [
    { dia: "2026-11-30", casos: 0 }, { dia: "2026-12-01", casos: 4 }, { dia: "2026-12-02", casos: 0 },
  ]);
});

test("nombreArchivo usa el conjunto, la fecha y el formato", () => {
  assert.strictEqual(r.nombreArchivo("casos", "csv", new Date("2026-12-03T05:00:00Z")), "sigep-casos-2026-12-03.csv");
});

function ejecutar(mw, req) {
  const res = { codigo: null, cuerpo: null, status(c) { this.codigo = c; return this; }, json(b) { this.cuerpo = b; return this; } };
  let siguio = false;
  mw(req, res, () => { siguio = true; });
  return { res, siguio };
}

test("permisoReporte: alcance por rol", () => {
  const casos = v.permisoReporte("casos");
  let o = ejecutar(casos, { usuario: { rol: "coordinador_municipal" } });
  assert.ok(o.siguio);
  const req = { usuario: { rol: "admin_albergue", albergue_id: "4" } };
  o = ejecutar(casos, req);
  assert.ok(o.siguio);
  assert.strictEqual(req.albergueId, 4);
  o = ejecutar(casos, { usuario: { rol: "admin_albergue", albergue_id: null } });
  assert.strictEqual(o.res.codigo, 403);
  o = ejecutar(casos, { usuario: { rol: "director_ips" } });
  assert.strictEqual(o.res.codigo, 403);
  o = ejecutar(v.permisoReporte("alertas"), { usuario: { rol: "director_ips" } });
  assert.ok(o.siguio);
  o = ejecutar(v.permisoReporte("resumen"), { usuario: { rol: "brigadista", albergue_id: 1 } });
  assert.strictEqual(o.res.codigo, 403);
  o = ejecutar(v.permisoReporte("resumen"), { usuario: { rol: "medico_triage" } });
  assert.strictEqual(o.res.codigo, 403);
});

test("validarExportacion: formato y fechas", () => {
  let req = { query: {} };
  let o = ejecutar(v.validarExportacion, req);
  assert.ok(o.siguio);
  assert.strictEqual(req.formato, "json");
  req = { query: { formato: "csv", desde: "2026-11-01", hasta: "2026-11-30" } };
  o = ejecutar(v.validarExportacion, req);
  assert.deepStrictEqual(req.filtrosReporte, { desde: "2026-11-01", hasta: "2026-11-30" });
  for (const query of [{ formato: "xml" }, { desde: "01/11/2026" }, { hasta: "2026-02-30" }, { desde: "2026-12-01", hasta: "2026-11-01" }]) {
    o = ejecutar(v.validarExportacion, { query });
    assert.strictEqual(o.res.codigo, 400, JSON.stringify(query));
  }
});

test("validarResumen: dias entre 1 y 90", () => {
  const req = { query: {} };
  ejecutar(v.validarResumen, req);
  assert.strictEqual(req.dias, 7);
  for (const dias of ["0", "91", "2.5", "abc"]) {
    assert.strictEqual(ejecutar(v.validarResumen, { query: { dias } }).res.codigo, 400, dias);
  }
  const ok = { query: { dias: "30" } };
  ejecutar(v.validarResumen, ok);
  assert.strictEqual(ok.dias, 30);
});
