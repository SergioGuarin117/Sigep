// PRUEBAS DE INTEGRACION de seguridad: se ejecutan contra un backend YA levantado con la BD de ejemplo
// (db/init/90-datos-ejemplo.sql). Sin SIGEP_URL se omiten, asi `npm test` sigue siendo rapido y sin BD.
//
//   cd backend
//   LOGIN_MAX_INTENTOS=5 LOGIN_MAX_INTENTOS_IP=500 REGISTRO_MAX_POR_HORA=1000 node index.js
//   SIGEP_URL=http://localhost:3000 SIGEP_LOGIN_MAX=5 node --test test/integracion/seguridad.test.js
const test = require("node:test");
const assert = require("node:assert");
const crypto = require("node:crypto");

const URL_BASE = process.env.SIGEP_URL;
const CLAVE = process.env.SIGEP_CLAVE || "Sigep2026*";
const LOGIN_MAX = Number(process.env.SIGEP_LOGIN_MAX || 5);
const omitir = URL_BASE ? false : "defina SIGEP_URL para correr las pruebas de integracion";

const CUENTAS = {
  brigadista: "brigadista@sigep.test",
  medico_triage: "medico@sigep.test",
  admin_albergue: "albergue@sigep.test",
  director_ips: "ips@sigep.test",
  coordinador_municipal: "coordinador@sigep.test",
};

async function http(metodo, ruta, { token, cuerpo, crudo, cabeceras = {} } = {}) {
  const h = { ...cabeceras };
  if (token) h.Authorization = `Bearer ${token}`;
  if (cuerpo !== undefined || crudo !== undefined) h["Content-Type"] = "application/json";
  const r = await fetch(URL_BASE + ruta, {
    method: metodo,
    headers: h,
    body: crudo !== undefined ? crudo : cuerpo !== undefined ? JSON.stringify(cuerpo) : undefined,
  });
  const texto = await r.text();
  let json = null;
  try { json = JSON.parse(texto); } catch { /* respuesta no JSON (CSV) */ }
  return { status: r.status, json, texto, cabeceras: r.headers };
}

const login = (correo, contrasena = CLAVE) => http("POST", "/api/auth/login", { cuerpo: { correo, contrasena } });
const base64url = (o) => Buffer.from(typeof o === "string" ? o : JSON.stringify(o)).toString("base64url");

const T = {}; // token por rol
test.before(async () => {
  if (omitir) return;
  for (const [rol, correo] of Object.entries(CUENTAS)) {
    const r = await login(correo);
    assert.strictEqual(r.status, 200, `login de ${rol}: ${r.texto}`);
    T[rol] = r.json.token;
  }
});

// ---------------------------------------------------------------- matriz de permisos
const TODOS = Object.keys(CUENTAS);
const MATRIZ = [
  // [ruta, roles con acceso]
  ["/api/usuarios", ["coordinador_municipal"]],
  ["/api/auditoria", ["coordinador_municipal"]],
  ["/api/auditoria/resumen", ["coordinador_municipal"]],
  ["/api/pacientes", ["brigadista", "medico_triage", "admin_albergue", "coordinador_municipal"]],
  ["/api/grupos-familiares", ["brigadista", "medico_triage", "admin_albergue", "coordinador_municipal"]],
  ["/api/triage/pendientes", ["medico_triage", "admin_albergue", "coordinador_municipal"]],
  ["/api/triage/ia/estado", ["medico_triage", "admin_albergue", "coordinador_municipal"]],
  ["/api/reportes/resumen", ["admin_albergue", "director_ips", "coordinador_municipal"]],
  ["/api/reportes/casos", ["admin_albergue", "coordinador_municipal"]],
  ["/api/reportes/alertas", ["admin_albergue", "director_ips", "coordinador_municipal"]],
  ["/api/matriz", ["medico_triage", "director_ips", "coordinador_municipal"]],
  ["/api/recomendaciones", ["medico_triage", "director_ips", "coordinador_municipal"]],
  ["/api/alertas/deteccion", ["medico_triage", "coordinador_municipal"]],
  // lectura abierta a cualquier sesion
  ["/api/albergues", TODOS],
  ["/api/ips", TODOS],
  ["/api/alertas", TODOS],
  ["/api/riesgo/albergues", TODOS],
];

for (const [ruta, permitidos] of MATRIZ) {
  test(`permisos GET ${ruta}`, { skip: omitir }, async () => {
    const sin = await http("GET", ruta);
    assert.strictEqual(sin.status, 401, "sin token debe ser 401");
    for (const rol of TODOS) {
      const r = await http("GET", ruta, { token: T[rol] });
      const esperado = permitidos.includes(rol);
      assert.ok(
        esperado ? r.status === 200 : r.status === 403,
        `${rol} en ${ruta}: se esperaba ${esperado ? 200 : 403} y llegó ${r.status}`
      );
    }
  });
}

test("escrituras reservadas: roles sin privilegio reciben 403", { skip: omitir }, async () => {
  const casos = [
    ["POST", "/api/albergues", "brigadista", { nombre: "X" }],
    ["POST", "/api/albergues", "director_ips", { nombre: "X" }],
    ["PATCH", "/api/usuarios/1", "admin_albergue", { activo: false }],
    ["POST", "/api/recomendaciones/generar", "medico_triage", {}],
    ["POST", "/api/alertas/detectar", "medico_triage", {}],
    ["PATCH", "/api/triage/1/confirmar", "brigadista", { nivel_final: "rojo" }],
    ["PATCH", "/api/triage/1/confirmar", "coordinador_municipal", { nivel_final: "rojo" }],
    ["POST", "/api/pacientes", "director_ips", { nombres: "A", apellidos: "B" }],
    ["PATCH", "/api/ips/1", "director_ips", { nombre: "Otra" }],
  ];
  for (const [metodo, ruta, rol, cuerpo] of casos) {
    const r = await http(metodo, ruta, { token: T[rol], cuerpo });
    assert.strictEqual(r.status, 403, `${rol} ${metodo} ${ruta} debió ser 403 y fue ${r.status}`);
  }
});

// ---------------------------------------------------------------- tokens
test("tokens: sin firma valida, algoritmo none o secreto ajeno se rechazan", { skip: omitir }, async () => {
  const base = T.coordinador_municipal.split(".");
  const carga = base[1];
  const candidatos = {
    "firma alterada": `${base[0]}.${carga}.${base[2].slice(0, -3)}AAA`,
    "sin firma": `${base[0]}.${carga}.`,
    "alg none": `${base64url({ alg: "none", typ: "JWT" })}.${carga}.`,
    "secreto ajeno": (() => {
      const cab = base64url({ alg: "HS256", typ: "JWT" });
      const cuerpo = base64url({ id: 1, rol: "coordinador_municipal", exp: Math.floor(Date.now() / 1000) + 600 });
      const firma = crypto.createHmac("sha256", "otro-secreto").update(`${cab}.${cuerpo}`).digest("base64url");
      return `${cab}.${cuerpo}.${firma}`;
    })(),
    "basura": "no-es-un-token",
  };
  for (const [nombre, token] of Object.entries(candidatos)) {
    const r = await http("GET", "/api/usuarios", { token });
    assert.strictEqual(r.status, 401, `${nombre} debió ser 401 y fue ${r.status}`);
  }
  const esquema = await http("GET", "/api/usuarios", { cabeceras: { Authorization: `Basic ${T.coordinador_municipal}` } });
  assert.strictEqual(esquema.status, 401);
});

test("el rol del token no manda: el rol vigente sale de la BD y una cuenta inactiva se corta al instante", { skip: omitir }, async () => {
  const correo = `seg.${Date.now()}@sigep.test`;
  const alta = await http("POST", "/api/auth/register", {
    cuerpo: { nombre: "Prueba", apellido: "Seguridad", correo, contrasena: "ClaveSegura1", rol: "coordinador_municipal" },
  });
  assert.strictEqual(alta.status, 201);
  assert.strictEqual(alta.json.usuario.rol, "brigadista", "el registro público no puede elegir rol");

  const sesion = await login(correo, "ClaveSegura1");
  const token = sesion.json.token;
  const id = sesion.json.usuario.id;
  assert.strictEqual((await http("GET", "/api/usuarios", { token })).status, 403);

  // Promoverlo a medico aplica con el MISMO token.
  const promover = await http("PATCH", `/api/usuarios/${id}`, { token: T.coordinador_municipal, cuerpo: { rol: "medico_triage" } });
  assert.strictEqual(promover.status, 200);
  assert.strictEqual((await http("GET", "/api/triage/pendientes", { token })).status, 200);

  // Desactivarlo corta el token vigente y el login.
  const baja = await http("PATCH", `/api/usuarios/${id}`, { token: T.coordinador_municipal, cuerpo: { activo: false } });
  assert.strictEqual(baja.status, 200);
  assert.strictEqual((await http("GET", "/api/triage/pendientes", { token })).status, 401);
  assert.strictEqual((await login(correo, "ClaveSegura1")).status, 401);
});

// ---------------------------------------------------------------- entradas hostiles
test("inyeccion SQL: se rechaza o se trata como texto, y las tablas siguen intactas", { skip: omitir }, async () => {
  const ataques = ["' OR '1'='1", "'; DROP TABLE usuarios; --", "\" OR 1=1 --", "admin@sigep.test'--"];
  for (const a of ataques) {
    const r = await login(a, a);
    assert.ok([400, 401].includes(r.status), `login con "${a}" devolvió ${r.status}`);
  }
  const rutas = [
    "/api/pacientes/1%20OR%201=1",
    "/api/pacientes/1;DROP%20TABLE%20pacientes",
    "/api/pacientes?albergue_id=1%20OR%201=1",
    "/api/pacientes?limite=1;DROP%20TABLE%20pacientes",
    "/api/auditoria?entidad=pacientes%27--",
    "/api/auditoria?usuario_id=1%20OR%201=1",
    "/api/reportes/casos?desde=2026-01-01%27--",
    "/api/alertas?albergue_id=1%20UNION%20SELECT%201",
  ];
  for (const ruta of rutas) {
    const r = await http("GET", ruta, { token: T.coordinador_municipal });
    assert.strictEqual(r.status, 400, `${ruta} debió ser 400 y fue ${r.status}`);
  }
  const buscar = await http("GET", "/api/pacientes?busqueda=%27%3B%20DROP%20TABLE%20pacientes%3B%20--", { token: T.coordinador_municipal });
  assert.strictEqual(buscar.status, 200, "un texto de búsqueda raro es solo texto");
  assert.strictEqual((await http("GET", "/api/pacientes", { token: T.coordinador_municipal })).status, 200);
  assert.strictEqual((await login(CUENTAS.brigadista)).status, 200);
});

test("cuerpo: JSON roto, demasiado grande y tipos equivocados no filtran detalles", { skip: omitir }, async () => {
  const roto = await http("POST", "/api/auth/login", { crudo: "{ no es json" });
  assert.strictEqual(roto.status, 400);
  assert.ok(!/at |node_modules|SyntaxError/.test(roto.texto), "no debe filtrar la traza");

  const grande = await http("POST", "/api/auth/login", { cuerpo: { correo: "a@b.co", contrasena: "x".repeat(300 * 1024) } });
  assert.strictEqual(grande.status, 413);

  for (const cuerpo of [{ correo: { $ne: null }, contrasena: { $ne: null } }, { correo: ["a"], contrasena: 12345 }, []]) {
    const r = await http("POST", "/api/auth/login", { cuerpo });
    assert.strictEqual(r.status, 400, JSON.stringify(cuerpo));
  }

  const largo = await http("POST", "/api/auth/register", {
    cuerpo: { nombre: "A", apellido: "B", correo: "largo@sigep.test", contrasena: "x".repeat(80) },
  });
  assert.strictEqual(largo.status, 400, "contraseña de más de 72 bytes");

  const noExiste = await http("GET", "/api/no-existe", { token: T.coordinador_municipal });
  assert.strictEqual(noExiste.status, 404);
  assert.ok(noExiste.json && noExiste.json.error, "el 404 es JSON");
});

test("cabeceras seguras en todas las respuestas, incluso en errores", { skip: omitir }, async () => {
  for (const r of [await http("GET", "/api/usuarios"), await http("GET", "/api/albergues", { token: T.brigadista }), await http("GET", "/api/no-existe")]) {
    const h = r.cabeceras;
    assert.strictEqual(h.get("x-content-type-options"), "nosniff");
    assert.strictEqual(h.get("x-frame-options"), "DENY");
    assert.strictEqual(h.get("cache-control"), "no-store");
    assert.ok(h.get("content-security-policy"));
    assert.strictEqual(h.get("x-powered-by"), null, "no anunciar la tecnología");
  }
});

// ---------------------------------------------------------------- fuerza bruta
test("fuerza bruta: tras el tope de fallos se bloquea esa cuenta desde esa IP, sin afectar a las demás", { skip: omitir }, async () => {
  const victima = `victima.${Date.now()}@sigep.test`;
  for (let i = 0; i < LOGIN_MAX; i++) {
    assert.strictEqual((await login(victima, `intento-${i}`)).status, 401);
  }
  const bloqueado = await login(victima, "otro-intento");
  assert.strictEqual(bloqueado.status, 429);
  assert.ok(Number(bloqueado.cabeceras.get("retry-after")) >= 1);
  assert.ok(bloqueado.json.reintentar_en_segundos >= 1);

  // Una cuenta real, con la clave correcta, sigue entrando.
  assert.strictEqual((await login(CUENTAS.medico_triage)).status, 200);
});

// ---------------------------------------------------------------- auditoria
async function auditoria(token, consulta) {
  return http("GET", `/api/auditoria?${consulta}`, { token });
}

// La bitacora se escribe al cerrar la respuesta: se reintenta un instante.
async function esperarRegistros(consulta, minimo) {
  for (let i = 0; i < 20; i++) {
    const r = await auditoria(T.coordinador_municipal, consulta);
    if (r.json.total >= minimo) return r.json;
    await new Promise((ok) => setTimeout(ok, 100));
  }
  return (await auditoria(T.coordinador_municipal, consulta)).json;
}

test("auditoria: quedan huella de consulta, creacion, edicion y exportacion de datos de salud", { skip: omitir }, async () => {
  const yo = (await http("GET", "/api/auth/yo", { token: T.admin_albergue })).json.usuario;
  const desde = new Date().toISOString().slice(0, 10);
  const antes = (await auditoria(T.coordinador_municipal, `usuario_id=${yo.id}&desde=${desde}`)).json.total;

  const lista = await http("GET", "/api/pacientes?limite=5", { token: T.admin_albergue });
  assert.strictEqual(lista.status, 200);
  const alta = await http("POST", "/api/pacientes", {
    token: T.admin_albergue,
    cuerpo: { nombres: "Auditoria", apellidos: "Prueba", albergue_id: yo.albergue_id },
  });
  assert.strictEqual(alta.status, 201, alta.texto);
  const pacienteId = alta.json.paciente.id;
  assert.strictEqual((await http("GET", `/api/pacientes/${pacienteId}`, { token: T.admin_albergue })).status, 200);
  assert.strictEqual((await http("PATCH", `/api/pacientes/${pacienteId}`, { token: T.admin_albergue, cuerpo: { observaciones: "x" } })).status, 200);
  assert.strictEqual((await http("GET", "/api/reportes/casos?formato=csv", { token: T.admin_albergue })).status, 200);

  const cuando = await esperarRegistros(`usuario_id=${yo.id}&desde=${desde}`, antes + 5);
  assert.ok(cuando.total >= antes + 5, `se esperaban 5 registros nuevos y hay ${cuando.total - antes}`);

  const sobreElPaciente = await esperarRegistros(`entidad=pacientes&entidad_id=${pacienteId}`, 3);
  const acciones = sobreElPaciente.registros.map((r) => r.accion).sort();
  assert.deepStrictEqual(acciones, ["consulta", "creacion", "edicion"]);
  for (const reg of sobreElPaciente.registros) {
    assert.strictEqual(reg.usuario_id, yo.id);
    assert.strictEqual(reg.rol, "admin_albergue");
    assert.ok(reg.ip, "se guarda la IP");
    assert.ok(reg.ocurrido_en);
  }

  const exportaciones = await esperarRegistros(`usuario_id=${yo.id}&accion=exportacion&desde=${desde}`, 1);
  assert.ok(exportaciones.registros.every((r) => r.entidad === "evaluaciones_triage"));
});

test("auditoria: los accesos denegados o fallidos no se registran como accesos", { skip: omitir }, async () => {
  const dir = (await http("GET", "/api/auth/yo", { token: T.director_ips })).json.usuario;
  const antes = (await auditoria(T.coordinador_municipal, `usuario_id=${dir.id}`)).json.total;
  assert.strictEqual((await http("GET", "/api/pacientes", { token: T.director_ips })).status, 403);
  assert.strictEqual((await http("GET", "/api/reportes/casos?formato=csv", { token: T.director_ips })).status, 403);
  await new Promise((ok) => setTimeout(ok, 300));
  const despues = (await auditoria(T.coordinador_municipal, `usuario_id=${dir.id}`)).json.total;
  assert.strictEqual(despues, antes);
});

test("auditoria: filtros validados y resumen por usuario", { skip: omitir }, async () => {
  for (const q of ["accion=borrar", "usuario_id=abc", "desde=ayer", "limite=0", "limite=5000", "desde=2026-12-31&hasta=2026-01-01"]) {
    assert.strictEqual((await auditoria(T.coordinador_municipal, q)).status, 400, q);
  }
  const r = await http("GET", "/api/auditoria/resumen?dias=7", { token: T.coordinador_municipal });
  assert.strictEqual(r.status, 200);
  assert.ok(Array.isArray(r.json.usuarios) && r.json.usuarios.length > 0);
  const fila = r.json.usuarios[0];
  for (const campo of ["usuario_id", "accesos", "consultas", "creaciones", "ediciones", "exportaciones", "ultimo_acceso"]) {
    assert.ok(campo in fila, `falta ${campo}`);
  }
  assert.strictEqual((await http("GET", "/api/auditoria/resumen?dias=0", { token: T.coordinador_municipal })).status, 400);
});
