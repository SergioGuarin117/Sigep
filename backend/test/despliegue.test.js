const test = require("node:test");
const assert = require("node:assert");
const { configuracionPool } = require("../src/config/dbConfig");

test("conexion local: usa DB_* y no activa SSL", () => {
  const c = configuracionPool({ DB_HOST: "postgres", DB_PORT: "5432", DB_NAME: "sigep_db", DB_USER: "u", DB_PASSWORD: "p" });
  assert.deepStrictEqual(c, { host: "postgres", port: 5432, database: "sigep_db", user: "u", password: "p", ssl: false, max: 10 });
});

test("DATABASE_URL: activa SSL verificado por defecto", () => {
  const c = configuracionPool({ DATABASE_URL: "postgresql://u:p@host.neon.tech/sigep" });
  assert.strictEqual(c.connectionString, "postgresql://u:p@host.neon.tech/sigep");
  assert.deepStrictEqual(c.ssl, { rejectUnauthorized: true });
  assert.strictEqual(c.host, undefined, "con URL no se usan las variables DB_*");
});

test("DATABASE_URL: ?sslmode=require se quita de la URL para que no pise la configuracion de SSL", () => {
  const c = configuracionPool({ DATABASE_URL: "postgresql://u:p@host/sigep?sslmode=require&channel_binding=require" });
  assert.ok(!c.connectionString.includes("sslmode"));
  assert.ok(c.connectionString.includes("channel_binding=require"), "otros parametros se conservan");
  assert.deepStrictEqual(c.ssl, { rejectUnauthorized: true });
});

test("DATABASE_URL: DB_SSL=false apaga el SSL y DB_SSL_VERIFICAR=false lo deja sin verificar certificado", () => {
  assert.strictEqual(configuracionPool({ DATABASE_URL: "postgresql://u:p@h/d", DB_SSL: "false" }).ssl, false);
  assert.deepStrictEqual(
    configuracionPool({ DATABASE_URL: "postgresql://u:p@h/d", DB_SSL_VERIFICAR: "false" }).ssl,
    { rejectUnauthorized: false },
  );
});

test("la contrasena con caracteres especiales en la URL se conserva", () => {
  const c = configuracionPool({ DATABASE_URL: "postgresql://u:p%40ss%2Fw@h/d?sslmode=require" });
  assert.ok(c.connectionString.includes("p%40ss%2Fw"));
});

test("DB_POOL_MAX acota las conexiones; un valor invalido vuelve al defecto", () => {
  assert.strictEqual(configuracionPool({ DATABASE_URL: "postgresql://u:p@h/d", DB_POOL_MAX: "4" }).max, 4);
  assert.strictEqual(configuracionPool({ DATABASE_URL: "postgresql://u:p@h/d", DB_POOL_MAX: "abc" }).max, 10);
});

test("una DATABASE_URL invalida da un error claro", () => {
  assert.throws(() => configuracionPool({ DATABASE_URL: "esto no es una url" }), /DATABASE_URL no es una URL valida/);
});

test("render.yaml define los dos servicios Docker y no lleva secretos escritos", () => {
  const fs = require("node:fs");
  const path = require("node:path");
  const texto = fs.readFileSync(path.join(__dirname, "..", "..", "render.yaml"), "utf8");
  assert.match(texto, /name: sigep-backend/);
  assert.match(texto, /name: sigep-ai/);
  assert.match(texto, /rootDir: backend/);
  assert.match(texto, /rootDir: ai-service/);
  assert.match(texto, /key: JWT_SECRET\s*\n\s*generateValue: true/);
  assert.match(texto, /key: DATABASE_URL\s*\n\s*sync: false/);
  assert.doesNotMatch(texto, /postgres(ql)?:\/\/\w+:\w+@/, "no debe haber una cadena de conexion con clave");
});
