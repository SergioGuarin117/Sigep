const test = require("node:test");
const assert = require("node:assert");
const http = require("node:http");
const { armarSeries, construirPeticion, detectarBrotes, tituloAlerta } = require("../src/services/brotesIA");

test("armarSeries ubica cada dia (0 = hoy = ultimo elemento)", () => {
  const m = armarSeries([
    { albergue_id: 1, sindrome: "febril", hace_dias: 0, casos: 2 },
    { albergue_id: 1, sindrome: "febril", hace_dias: 2, casos: 1 },
    { albergue_id: 1, sindrome: "trauma", hace_dias: 0, casos: 9 }, // no vigilado
    { albergue_id: 1, sindrome: "febril", hace_dias: 9, casos: 4 }, // fuera de la ventana de 5 dias
  ], 5);
  assert.deepStrictEqual(m.get(1), { febril: [0, 0, 1, 0, 2] });
});

test("construirPeticion envia solo albergues con casos recientes y sus vecinos con casos", () => {
  const filas = [
    { albergue_id: 1, sindrome: "gastrointestinal", hace_dias: 0, casos: 3 },
    { albergue_id: 2, sindrome: "gastrointestinal", hace_dias: 1, casos: 1 },
    { albergue_id: 3, sindrome: "febril", hace_dias: 10, casos: 5 }, // solo en la linea base
  ];
  const p = construirPeticion({
    albergues: [{ id: 1, poblacion: 40 }, { id: 2, poblacion: 10 }, { id: 3, poblacion: 5 }, { id: 4, poblacion: 5 }],
    filas,
    vecinos: [
      { albergue_id: 1, vecino_id: 2, distancia_m: 1500.4 },
      { albergue_id: 1, vecino_id: 3, distancia_m: 900 },
      { albergue_id: 2, vecino_id: 1, distancia_m: 1500 },
    ],
    dias: 3, diasBase: 12,
  });
  assert.strictEqual(p.dias, 3);
  assert.deepStrictEqual(p.albergues.map((a) => a.id), [1, 2]);
  assert.deepStrictEqual(p.albergues[0].vecinos, [{ id: 2, distancia_m: 1500 }]);
  assert.strictEqual(p.albergues[0].series.gastrointestinal.length, 15);
  assert.strictEqual(p.albergues[0].series.gastrointestinal[14], 3);
  assert.strictEqual(p.albergues[0].poblacion, 40);
  assert.ok(!JSON.stringify(p).includes("nombre"), "no viajan nombres");
});

test("tituloAlerta", () => {
  assert.strictEqual(tituloAlerta("gastrointestinal", "El Pinar"), "Posible brote gastrointestinal en El Pinar");
});

function servidor(manejador) {
  return new Promise((resolver) => {
    const s = http.createServer(manejador).listen(0, "127.0.0.1", () => resolver({ s, url: `http://127.0.0.1:${s.address().port}` }));
  });
}
const BROTE = { albergue_id: 1, sindrome: "febril", nivel: "alta", casos_ventana: 5, esperados: 0.4, p_valor: 0.001, riesgo: 0.999, tasa_ataque: null, vecinos_afectados: [], motivos: ["x"], avisos: [] };

test("detectarBrotes devuelve los brotes de la IA y valida el formato", async () => {
  const { s, url } = await servidor((req, res) => {
    res.setHeader("Content-Type", "application/json");
    res.end(JSON.stringify({ brotes: [BROTE], analizados: 1, version: "brotes-1.0" }));
  });
  const r = await detectarBrotes({ dias: 3, albergues: [] }, { url, timeoutMs: 1000, activo: true });
  s.close();
  assert.strictEqual(r.disponible, true);
  assert.strictEqual(r.brotes[0].nivel, "alta");
});

test("detectarBrotes: respuesta invalida, error HTTP, apagada y sin conexion no lanzan", async () => {
  let modo = "invalida";
  const { s, url } = await servidor((req, res) => {
    if (modo === "500") { res.statusCode = 500; return res.end("{}"); }
    res.setHeader("Content-Type", "application/json");
    res.end(JSON.stringify({ brotes: [{ ...BROTE, nivel: "apocaliptica" }], analizados: 1, version: "v" }));
  });
  const opc = { url, timeoutMs: 1000, activo: true };
  assert.deepStrictEqual(await detectarBrotes({}, opc), { disponible: false, motivo: "respuesta_invalida" });
  modo = "500";
  assert.deepStrictEqual(await detectarBrotes({}, opc), { disponible: false, motivo: "error_servicio" });
  s.close();
  assert.deepStrictEqual(await detectarBrotes({}, { ...opc, activo: false }), { disponible: false, motivo: "desactivada" });
  assert.strictEqual((await detectarBrotes({}, opc)).motivo, "sin_conexion");
});

test("detectarBrotes: tiempo agotado", async () => {
  const { s, url } = await servidor(() => {}); // nunca responde
  const r = await detectarBrotes({}, { url, timeoutMs: 100, activo: true });
  s.closeAllConnections();
  s.close();
  assert.deepStrictEqual(r, { disponible: false, motivo: "tiempo_agotado" });
});
