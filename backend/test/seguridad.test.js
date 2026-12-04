const test = require("node:test");
const assert = require("node:assert");
const { EventEmitter } = require("node:events");
const { crearLimitador } = require("../src/services/limitador");
const { revisarConfiguracion } = require("../src/services/configSegura");
const seg = require("../src/middlewares/seguridad");
const { auditar } = require("../src/middlewares/auditoria");
const va = require("../src/middlewares/validarAuditoria");
const vauth = require("../src/middlewares/validarAuth");

// Respuesta falsa: guarda estado, cabeceras y cuerpo, y emite "finish" como Express.
function crearRes() {
  const res = new EventEmitter();
  Object.assign(res, {
    statusCode: 200, cabeceras: {}, cuerpo: undefined, headersSent: false,
    set(k, v) { this.cabeceras[k.toLowerCase()] = v; return this; },
    status(c) { this.statusCode = c; return this; },
    json(b) { this.cuerpo = b; this.headersSent = true; this.emit("finish"); return this; },
  });
  return res;
}
function pasar(mw, req, res = crearRes()) {
  let siguio = false;
  mw(req, res, () => { siguio = true; });
  return { res, siguio };
}

// ------------------------------------------------------------------ limitador
test("limitador: cuenta dentro de la ventana, bloquea al pasar el tope y se libera al vencer", () => {
  let t = 1000;
  const l = crearLimitador({ max: 3, ventanaMs: 10_000, ahora: () => t });
  for (let i = 0; i < 3; i++) assert.strictEqual(l.registrar("a").bloqueado, false);
  const cuarto = l.registrar("a");
  assert.strictEqual(cuarto.bloqueado, true);
  assert.strictEqual(cuarto.reintentarEnSeg, 10);
  assert.strictEqual(l.registrar("b").bloqueado, false, "otra clave no se afecta");
  t += 9_000;
  assert.strictEqual(l.registrar("a").reintentarEnSeg, 1);
  t += 1_000; // vence
  assert.strictEqual(l.registrar("a").bloqueado, false);
  assert.strictEqual(l.consultar("a").restantes, 2);
});

test("limitador: consultar no suma, bloquea al llegar al tope y limpiar libera memoria", () => {
  let t = 0;
  const l = crearLimitador({ max: 2, ventanaMs: 1000, ahora: () => t });
  assert.strictEqual(l.consultar("x").bloqueado, false);
  assert.strictEqual(l.tamano, 0);
  l.registrar("x"); l.registrar("x");
  assert.strictEqual(l.consultar("x").bloqueado, true);
  assert.strictEqual(l.consultar("x").bloqueado, true, "consultar no cambia la cuenta");
  l.reiniciar("x");
  assert.strictEqual(l.consultar("x").bloqueado, false);
  l.registrar("y"); l.registrar("z");
  t = 5000;
  l.limpiar();
  assert.strictEqual(l.tamano, 0);
});

// ------------------------------------------------------------------ middlewares
test("cabecerasSeguras: nosniff, sin marcos, sin cache; HSTS solo por HTTPS", () => {
  const http = pasar(seg.cabecerasSeguras, { headers: {} });
  assert.ok(http.siguio);
  assert.strictEqual(http.res.cabeceras["x-content-type-options"], "nosniff");
  assert.strictEqual(http.res.cabeceras["x-frame-options"], "DENY");
  assert.strictEqual(http.res.cabeceras["cache-control"], "no-store");
  assert.match(http.res.cabeceras["content-security-policy"], /default-src 'none'/);
  assert.strictEqual(http.res.cabeceras["strict-transport-security"], undefined);
  const https = pasar(seg.cabecerasSeguras, { headers: { "x-forwarded-proto": "https" } });
  assert.match(https.res.cabeceras["strict-transport-security"], /max-age=/);
});

test("limitarPeticiones: responde 429 con Retry-After al pasar el tope por IP", () => {
  const mw = seg.limitarPeticiones({ max: 2, ventanaMs: 60_000 });
  const req = { ip: "10.0.0.1", headers: {} };
  assert.ok(pasar(mw, req).siguio);
  assert.ok(pasar(mw, req).siguio);
  const r = pasar(mw, req);
  assert.strictEqual(r.siguio, false);
  assert.strictEqual(r.res.statusCode, 429);
  assert.ok(Number(r.res.cabeceras["retry-after"]) >= 1);
  assert.ok(pasar(mw, { ip: "10.0.0.2", headers: {} }).siguio, "otra IP no se afecta");
});

test("limitarLogin: solo cuentan los 401; bloquea por IP+correo; un 200 reinicia", () => {
  const mw = seg.limitarLogin({ maxPorCuenta: 3, maxPorIp: 100, ventanaMs: 60_000 });
  const intento = (correo, estado, ip = "1.1.1.1") => {
    const res = crearRes();
    const r = pasar(mw, { ip, body: { correo } }, res);
    if (r.siguio) { res.statusCode = estado; res.emit("finish"); }
    return r;
  };
  intento("A@x.co", 200); intento("a@x.co", 200); // los exitosos no suman
  for (let i = 0; i < 3; i++) assert.ok(intento("a@x.co", 401).siguio);
  const bloqueado = intento("A@X.CO", 401); // mayusculas no evaden el bloqueo
  assert.strictEqual(bloqueado.siguio, false);
  assert.strictEqual(bloqueado.res.statusCode, 429);
  assert.ok(intento("otra@x.co", 401).siguio, "otro correo sigue libre");
  assert.ok(intento("a@x.co", 401, "2.2.2.2").siguio, "otra IP sigue libre");
});

test("limitarLogin: un exito antes del tope reinicia los fallos de esa cuenta", () => {
  const mw = seg.limitarLogin({ maxPorCuenta: 3, maxPorIp: 100, ventanaMs: 60_000 });
  const intento = (estado) => {
    const res = crearRes();
    const r = pasar(mw, { ip: "9.9.9.9", body: { correo: "b@x.co" } }, res);
    if (r.siguio) { res.statusCode = estado; res.emit("finish"); }
    return r;
  };
  intento(401); intento(401);
  intento(200);
  intento(401); intento(401);
  assert.ok(intento(401).siguio, "tras el reinicio caben otros tres fallos");
  assert.strictEqual(intento(401).siguio, false);
});

test("limitarLogin: el tope por IP frena el rociado de muchas cuentas", () => {
  const mw = seg.limitarLogin({ maxPorCuenta: 5, maxPorIp: 4, ventanaMs: 60_000 });
  for (let i = 0; i < 4; i++) {
    const res = crearRes();
    pasar(mw, { ip: "7.7.7.7", body: { correo: `u${i}@x.co` } }, res);
    res.statusCode = 401; res.emit("finish");
  }
  assert.strictEqual(pasar(mw, { ip: "7.7.7.7", body: { correo: "nuevo@x.co" } }).res.statusCode, 429);
});

test("limitarRegistro: tope de cuentas por IP", () => {
  const mw = seg.limitarRegistro({ max: 1, ventanaMs: 60_000 });
  assert.ok(pasar(mw, { ip: "3.3.3.3" }).siguio);
  assert.strictEqual(pasar(mw, { ip: "3.3.3.3" }).res.statusCode, 429);
});

test("manejarErrores: JSON como respuesta, sin traza ni detalles internos", () => {
  const llamar = (error) => {
    const res = crearRes();
    seg.manejarErrores(error, {}, res, () => assert.fail("no debía delegar"));
    return res;
  };
  const roto = Object.assign(new SyntaxError("Unexpected token"), { type: "entity.parse.failed", status: 400 });
  assert.deepStrictEqual([llamar(roto).statusCode, llamar(roto).cuerpo.error], [400, "El cuerpo no es un JSON válido"]);
  assert.strictEqual(llamar(Object.assign(new Error("big"), { type: "entity.too.large", status: 413 })).statusCode, 413);
  const interno = llamar(new Error('relation "usuarios" does not exist at /app/src/models/x.js'));
  assert.strictEqual(interno.statusCode, 500);
  assert.ok(!JSON.stringify(interno.cuerpo).includes("usuarios"), "no filtra el mensaje interno");
  const yaEnviado = crearRes(); yaEnviado.headersSent = true;
  let delego = false;
  seg.manejarErrores(new Error("x"), {}, yaEnviado, () => { delego = true; });
  assert.ok(delego);
});

test("rutaNoEncontrada responde 404 JSON", () => {
  const res = crearRes();
  seg.rutaNoEncontrada({}, res);
  assert.strictEqual(res.statusCode, 404);
  assert.ok(res.cuerpo.error);
});

// ------------------------------------------------------------------ configuracion
test("revisarConfiguracion: sin secreto es error; corto o de ejemplo es aviso", () => {
  assert.strictEqual(revisarConfiguracion({}).errores.length, 1);
  assert.strictEqual(revisarConfiguracion({ JWT_SECRET: "x".repeat(40) }).errores.length, 0);
  assert.strictEqual(revisarConfiguracion({ JWT_SECRET: "x".repeat(40) }).avisos.length, 0);
  assert.strictEqual(revisarConfiguracion({ JWT_SECRET: "corto" }).avisos.length, 1);
  assert.strictEqual(revisarConfiguracion({ JWT_SECRET: "secreto" }).avisos.length, 2);
});

// ------------------------------------------------------------------ validacion de credenciales
test("validarRegistro: contraseña de mas de 72 bytes se rechaza (cuenta bytes, no letras)", () => {
  const valida = { nombre: "A", apellido: "B", correo: "a@b.co" };
  assert.ok(pasar(vauth.validarRegistro, { body: { ...valida, contrasena: "x".repeat(72) } }).siguio);
  assert.strictEqual(pasar(vauth.validarRegistro, { body: { ...valida, contrasena: "x".repeat(73) } }).res.statusCode, 400);
  assert.strictEqual(pasar(vauth.validarRegistro, { body: { ...valida, contrasena: "ñ".repeat(37) } }).res.statusCode, 400, "37 ñ = 74 bytes");
});

test("validarLogin: tipos raros y entradas gigantes no pasan", () => {
  for (const body of [{ correo: { $ne: 1 }, contrasena: "x" }, { correo: "a@b.co", contrasena: ["x"] }, { correo: "a".repeat(300), contrasena: "x" }, { correo: "a@b.co", contrasena: "x".repeat(2000) }]) {
    assert.strictEqual(pasar(vauth.validarLogin, { body }).res.statusCode, 400, JSON.stringify(body).slice(0, 60));
  }
  assert.ok(pasar(vauth.validarLogin, { body: { correo: " a@b.co ", contrasena: "x" } }).siguio);
});

// ------------------------------------------------------------------ auditoria (middleware)
function conAuditoria(args, { estado = 200, cuerpo = { ok: true }, req = {} } = {}) {
  const registros = [];
  const mw = auditar(args[0], args[1], args[2], { registrar: async (r) => { registros.push(r); } });
  const res = crearRes();
  const reqCompleto = { usuario: { id: 7 }, params: {}, ip: "::ffff:10.1.2.3", ...req };
  mw(reqCompleto, res, () => {});
  res.statusCode = estado;
  res.json(cuerpo);
  return registros;
}

test("auditar: registra quien, que, sobre que id y desde donde, al terminar la respuesta", async () => {
  const r = conAuditoria(["consulta", "pacientes"], { req: { params: { id: 42 } } });
  await new Promise((ok) => setImmediate(ok));
  assert.deepStrictEqual(r, [{ usuarioId: 7, accion: "consulta", entidad: "pacientes", entidadId: 42, ip: "::ffff:10.1.2.3" }]);
});

test("auditar: en altas toma el id del cuerpo de la respuesta; sin id queda null", async () => {
  const alta = conAuditoria(["creacion", "pacientes", (req, cuerpo) => cuerpo.paciente.id], { estado: 201, cuerpo: { paciente: { id: 9 } } });
  assert.strictEqual(alta[0].entidadId, 9);
  const lista = conAuditoria(["consulta", "pacientes", () => null]);
  assert.strictEqual(lista[0].entidadId, null);
  const roto = conAuditoria(["creacion", "pacientes", (req, cuerpo) => cuerpo.no.existe.id], { estado: 201 });
  assert.strictEqual(roto[0].entidadId, null, "un extractor que falla no rompe la bitacora");
  const texto = conAuditoria(["consulta", "pacientes", () => "abc"]);
  assert.strictEqual(texto[0].entidadId, null);
});

test("auditar: no registra errores (>=400) ni peticiones sin usuario", () => {
  assert.strictEqual(conAuditoria(["consulta", "pacientes"], { estado: 403 }).length, 0);
  assert.strictEqual(conAuditoria(["consulta", "pacientes"], { estado: 500 }).length, 0);
  assert.strictEqual(conAuditoria(["consulta", "pacientes"], { req: { usuario: undefined } }).length, 0);
});

test("auditar: si la bitacora falla, la peticion no se rompe", async () => {
  const mw = auditar("consulta", "pacientes", undefined, { registrar: async () => { throw new Error("BD caída"); } });
  const res = crearRes();
  const errores = [];
  const original = console.error;
  console.error = (...a) => errores.push(a.join(" "));
  try {
    mw({ usuario: { id: 1 }, params: {} }, res, () => {});
    res.json({ ok: true });
    await new Promise((ok) => setImmediate(ok));
  } finally {
    console.error = original;
  }
  assert.strictEqual(res.statusCode, 200);
  assert.ok(errores.some((e) => e.includes("BD caída")));
});

test("auditar: una accion inventada falla al definir la ruta; la IP se recorta a 45", async () => {
  assert.throws(() => auditar("lectura", "pacientes"), /accion desconocida/);
  const r = conAuditoria(["consulta", "pacientes"], { req: { ip: "x".repeat(80) } });
  assert.strictEqual(r[0].ip.length, 45);
});

// ------------------------------------------------------------------ auditoria (filtros)
test("validarFiltros de auditoria: acepta filtros validos y rechaza el resto", () => {
  const ok = pasar(va.validarFiltros, { query: { usuario_id: "3", accion: "consulta", entidad: "pacientes", entidad_id: "9", desde: "2026-01-01", hasta: "2026-12-31", limite: "20" } });
  assert.ok(ok.siguio);
  assert.deepStrictEqual(ok.res.cuerpo, undefined);
  for (const query of [{ accion: "borrar" }, { usuario_id: "-1" }, { usuario_id: "1.5" }, { entidad: "pacientes;--" }, { entidad: "A".repeat(61) }, { desde: "2026-02-30" }, { limite: "201" }, { desde: "2026-05-01", hasta: "2026-04-01" }]) {
    assert.strictEqual(pasar(va.validarFiltros, { query }).res.statusCode, 400, JSON.stringify(query));
  }
});

test("validarResumen de auditoria: dias entre 1 y 365", () => {
  const req = { query: {} };
  assert.ok(pasar(va.validarResumen, req).siguio);
  assert.strictEqual(req.dias, 7);
  for (const dias of ["0", "366", "x", "1.5"]) assert.strictEqual(pasar(va.validarResumen, { query: { dias } }).res.statusCode, 400, dias);
});
