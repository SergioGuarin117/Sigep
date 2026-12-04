// Mantiene docs/openapi.yaml sincronizado con las rutas reales: si alguien agrega, quita o renombra una ruta
// sin actualizar la especificación, esta prueba falla. No necesita servidor, BD ni librerías de YAML.
const test = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");
const { ROLES_VALIDOS } = require("../src/constants/roles");

const RAIZ = path.join(__dirname, "..");
const METODOS = ["get", "post", "put", "patch", "delete"];

// ---- rutas del código: lee routes/index.js (montajes) y cada archivo *Routes.js
function rutasDelCodigo() {
  const dirRutas = path.join(RAIZ, "src", "routes");
  const indice = fs.readFileSync(path.join(dirRutas, "index.js"), "utf8");
  const montajes = [...indice.matchAll(/router\.use\(\s*"([^"]+)"\s*,\s*(\w+)\s*\)/g)].map((m) => ({ base: m[1], variable: m[2] }));
  const rutas = new Set();
  for (const { base, variable } of montajes) {
    const archivo = path.join(dirRutas, `${variable}.js`);
    const fuente = fs.readFileSync(archivo, "utf8");
    for (const m of fuente.matchAll(/router\.(get|post|put|patch|delete)\(\s*"([^"]*)"/g)) {
      const sub = m[2] === "/" ? "" : m[2];
      let ruta = (base === "/" ? "" : base) + sub;
      if (ruta === "") ruta = "/";
      rutas.add(`${m[1].toUpperCase()} ${ruta.replace(/:(\w+)/g, "{$1}")}`);
    }
  }
  return rutas;
}

// ---- operaciones de la especificación (lectura por indentación: paths a 2 espacios, métodos a 4)
function leerEspecificacion() {
  const texto = fs.readFileSync(path.join(RAIZ, "..", "docs", "openapi.yaml"), "utf8");
  const lineas = texto.split("\n");
  const operaciones = new Map(); // "GET /ruta" -> { roles, publica, codigos, linea }
  let enPaths = false;
  let ruta = null;
  let op = null;
  const definidos = { schemas: new Set(), parameters: new Set(), responses: new Set() };
  let seccion = null;
  let enComponents = false;

  lineas.forEach((linea, i) => {
    if (/^paths:\s*$/.test(linea)) { enPaths = true; enComponents = false; return; }
    if (/^components:\s*$/.test(linea)) { enPaths = false; enComponents = true; return; }
    if (/^\S/.test(linea) && !/^(paths|components):/.test(linea)) { enPaths = false; enComponents = false; }

    if (enComponents) {
      const s = /^  (schemas|parameters|responses|securitySchemes):\s*$/.exec(linea);
      if (s) { seccion = s[1]; return; }
      const nombre = /^    ([A-Za-z0-9_]+):/.exec(linea);
      if (nombre && definidos[seccion]) definidos[seccion].add(nombre[1]);
      return;
    }
    if (!enPaths) return;

    const r = /^  (\/\S*):\s*$/.exec(linea);
    if (r) { ruta = r[1]; op = null; return; }
    const m = /^    (get|post|put|patch|delete):\s*$/.exec(linea);
    if (m && ruta) {
      op = { roles: null, publica: false, codigos: new Set(), linea: i + 1 };
      operaciones.set(`${m[1].toUpperCase()} ${ruta}`, op);
      return;
    }
    if (!op) return;
    const roles = /^      x-roles:\s*\[(.*)\]\s*$/.exec(linea);
    if (roles) op.roles = roles[1].split(",").map((x) => x.trim()).filter(Boolean);
    if (/^      security:\s*\[\]\s*$/.test(linea)) op.publica = true;
    const codigo = /^        "(\d{3})":/.exec(linea);
    if (codigo) op.codigos.add(codigo[1]);
  });

  const refs = [...texto.matchAll(/\$ref:\s*"#\/components\/(\w+)\/([A-Za-z0-9_]+)"/g)].map((m) => ({ seccion: m[1], nombre: m[2] }));
  return { operaciones, refs, definidos, texto };
}

const espec = leerEspecificacion();
const codigo = rutasDelCodigo();

test("openapi: cada ruta del código está documentada", () => {
  const faltan = [...codigo].filter((r) => !espec.operaciones.has(r));
  assert.deepStrictEqual(faltan, [], `Rutas sin documentar en docs/openapi.yaml: ${faltan.join(", ")}`);
});

test("openapi: no documenta rutas que ya no existen", () => {
  const sobran = [...espec.operaciones.keys()].filter((r) => !codigo.has(r));
  assert.deepStrictEqual(sobran, [], `Rutas de openapi.yaml que no existen en el código: ${sobran.join(", ")}`);
});

test("openapi: se leyeron las rutas esperadas (la prueba no es vacía)", () => {
  assert.ok(codigo.size >= 50, `solo ${codigo.size} rutas en el código`);
  assert.strictEqual(codigo.size, espec.operaciones.size);
});

test("openapi: toda operación declara sus roles y son roles válidos", () => {
  for (const [clave, op] of espec.operaciones) {
    assert.ok(op.roles && op.roles.length, `${clave} (línea ${op.linea}) no tiene x-roles`);
    for (const rol of op.roles) {
      assert.ok([...ROLES_VALIDOS, "publico", "sesion"].includes(rol), `${clave}: rol desconocido "${rol}"`);
    }
    if (op.roles.includes("publico")) assert.ok(op.publica, `${clave}: es pública pero no declara security: []`);
    if (op.publica) assert.deepStrictEqual(op.roles, ["publico"], `${clave}: security vacío solo para rutas públicas`);
  }
});

test("openapi: respuestas coherentes con los roles (401 si hay sesión, 403 si hay restricción de rol)", () => {
  for (const [clave, op] of espec.operaciones) {
    assert.ok(op.codigos.size > 0, `${clave} no declara respuestas`);
    if (!op.publica) assert.ok(op.codigos.has("401"), `${clave} requiere sesión pero no documenta 401`);
    const restringida = op.roles.some((r) => ROLES_VALIDOS.includes(r));
    if (restringida) assert.ok(op.codigos.has("403"), `${clave} restringe por rol pero no documenta 403`);
  }
});

test("openapi: todas las referencias $ref apuntan a algo definido", () => {
  assert.ok(espec.refs.length > 100);
  for (const { seccion, nombre } of espec.refs) {
    assert.ok(espec.definidos[seccion] && espec.definidos[seccion].has(nombre), `$ref roto: #/components/${seccion}/${nombre}`);
  }
});

test("openapi: los roles del backend coinciden con el enum Rol", () => {
  const bloque = /\n    Rol:\n      type: string\n      enum: \[(.*)\]/.exec(espec.texto);
  assert.ok(bloque, "no se encontró el esquema Rol");
  const enSpec = bloque[1].split(",").map((x) => x.trim()).sort();
  assert.deepStrictEqual(enSpec, [...ROLES_VALIDOS].sort());
});

test("openapi: las rutas de código leídas usan todos los métodos conocidos", () => {
  const usados = new Set([...codigo].map((r) => r.split(" ")[0].toLowerCase()));
  for (const m of METODOS) assert.ok(usados.has(m), `no se leyó ninguna ruta ${m.toUpperCase()}: revisa la expresión regular`);
});
