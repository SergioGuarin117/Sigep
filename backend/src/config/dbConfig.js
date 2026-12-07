// Arma la configuracion del pool de PostgreSQL a partir de variables de entorno.
// Dos formas de conectarse:
//   - Local / Docker Compose: DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD (sin SSL).
//   - Nube (Neon, Supabase, Render...): DATABASE_URL, con SSL activado por defecto.
// Variables opcionales: DB_SSL=true|false, DB_SSL_VERIFICAR=false (solo si el proveedor usa un certificado propio),
// DB_POOL_MAX (conexiones simultaneas; los planes gratis permiten pocas).

function aBooleano(valor) {
  if (valor === undefined || valor === "") return undefined;
  return !["false", "0", "no"].includes(String(valor).trim().toLowerCase());
}

// Quita ?sslmode=... de la URL: el SSL lo decidimos aqui, de forma explicita, para que la URL no lo pise.
function sinSslmode(url) {
  try {
    const u = new URL(url);
    u.searchParams.delete("sslmode");
    return u.toString();
  } catch {
    throw new Error("DATABASE_URL no es una URL valida (debe verse como postgresql://usuario:clave@host/base).");
  }
}

function configuracionPool(env = process.env) {
  const max = Number(env.DB_POOL_MAX) > 0 ? Number(env.DB_POOL_MAX) : 10;
  const url = (env.DATABASE_URL || "").trim();

  if (url) {
    const ssl = aBooleano(env.DB_SSL) ?? true;
    const verificar = aBooleano(env.DB_SSL_VERIFICAR) ?? true;
    return {
      connectionString: sinSslmode(url),
      ssl: ssl ? { rejectUnauthorized: verificar } : false,
      max,
    };
  }

  const ssl = aBooleano(env.DB_SSL) ?? false;
  const verificar = aBooleano(env.DB_SSL_VERIFICAR) ?? true;
  return {
    host: env.DB_HOST,
    port: Number(env.DB_PORT),
    database: env.DB_NAME,
    user: env.DB_USER,
    password: env.DB_PASSWORD,
    ssl: ssl ? { rejectUnauthorized: verificar } : false,
    max,
  };
}

module.exports = { configuracionPool };
