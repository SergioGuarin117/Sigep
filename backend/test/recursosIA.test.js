const test = require("node:test");
const assert = require("node:assert");
const http = require("node:http");
const { recomendarRecursos } = require("../src/services/recursosIA");

function servidor(manejador) {
  return new Promise((resolver) => {
    const s = http.createServer(manejador).listen(0, "127.0.0.1", () => resolver({ s, url: `http://127.0.0.1:${s.address().port}` }));
  });
}
const CENTRO = (id) => ({ tipo: "ips", id, nombre: `IPS ${id}` });
const REC = { tipo: "medicamento", clave: "suero oral", etiqueta: "Suero oral", cantidad: 60, origen: CENTRO(1), destino: CENTRO(2), distancia_m: 3000, prioridad: 2, justificacion: "x" };
const FALTA = { tipo: "cama", clave: "camas uci", etiqueta: "Camas UCI", centro: CENTRO(2), faltante: 1, prioridad: 3 };

test("recomendarRecursos devuelve lo que calcula la IA y envia el cuerpo tal cual", async () => {
  let recibido;
  const { s, url } = await servidor((req, res) => {
    let cuerpo = "";
    req.on("data", (c) => { cuerpo += c; });
    req.on("end", () => {
      recibido = { url: req.url, cuerpo: JSON.parse(cuerpo) };
      res.setHeader("Content-Type", "application/json");
      res.end(JSON.stringify({ recomendaciones: [REC], sin_cubrir: [FALTA], version: "recursos-1.0" }));
    });
  });
  const r = await recomendarRecursos({ necesidades: [], excedentes: [], distancias: [] }, { url, timeoutMs: 1000, activo: true });
  s.close();
  assert.strictEqual(recibido.url, "/recursos/recomendar");
  assert.deepStrictEqual(Object.keys(recibido.cuerpo), ["necesidades", "excedentes", "distancias"]);
  assert.strictEqual(r.disponible, true);
  assert.strictEqual(r.recomendaciones[0].cantidad, 60);
  assert.strictEqual(r.sin_cubrir[0].faltante, 1);
});

test("recomendarRecursos: respuesta invalida, error HTTP, apagada y sin conexion no lanzan", async () => {
  const original = console.error;
  console.error = () => {};
  let modo = "invalida";
  const { s, url } = await servidor((req, res) => {
    if (modo === "500") { res.statusCode = 500; return res.end("{}"); }
    res.setHeader("Content-Type", "application/json");
    res.end(JSON.stringify({ recomendaciones: [{ ...REC, cantidad: -5 }], sin_cubrir: [], version: "v" }));
  });
  const opc = { url, timeoutMs: 1000, activo: true };
  assert.deepStrictEqual(await recomendarRecursos({}, opc), { disponible: false, motivo: "respuesta_invalida" });
  modo = "500";
  assert.deepStrictEqual(await recomendarRecursos({}, opc), { disponible: false, motivo: "error_servicio" });
  s.close();
  assert.deepStrictEqual(await recomendarRecursos({}, { ...opc, activo: false }), { disponible: false, motivo: "desactivada" });
  assert.strictEqual((await recomendarRecursos({}, opc)).motivo, "sin_conexion");
  console.error = original;
});

test("recomendarRecursos: tiempo agotado", async () => {
  const original = console.error;
  console.error = () => {};
  const { s, url } = await servidor(() => {});
  const r = await recomendarRecursos({}, { url, timeoutMs: 100, activo: true });
  s.closeAllConnections();
  s.close();
  console.error = original;
  assert.deepStrictEqual(r, { disponible: false, motivo: "tiempo_agotado" });
});
