// MIDDLEWARES de seguridad transversal: cabeceras, limites de uso y manejo de errores.
const { crearLimitador } = require("../services/limitador");
const env = require("../config/env");

// Cabeceras de una API JSON: sin sniffing, sin marcos, sin cache de datos de salud.
function cabecerasSeguras(req, res, next) {
  res.set("X-Content-Type-Options", "nosniff");
  res.set("X-Frame-Options", "DENY");
  res.set("Referrer-Policy", "no-referrer");
  res.set("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
  res.set("Cross-Origin-Resource-Policy", "same-origin");
  res.set("Cache-Control", "no-store");
  res.set("Pragma", "no-cache");
  // HSTS solo si la peticion llego por HTTPS (p. ej. detras de un proxy con TLS).
  if (req.secure || req.headers["x-forwarded-proto"] === "https") {
    res.set("Strict-Transport-Security", "max-age=15552000; includeSubDomains");
  }
  next();
}

function responder429(res, estado, texto) {
  res.set("Retry-After", String(estado.reintentarEnSeg));
  return res.status(429).json({ error: texto, reintentar_en_segundos: estado.reintentarEnSeg });
}

function ipDe(req) {
  return (req.ip || (req.socket && req.socket.remoteAddress) || "desconocida").toString();
}

// Tope general por IP (muy holgado: varios dispositivos de un albergue pueden compartir la red).
function limitarPeticiones({ max = env.API_MAX_POR_MINUTO, ventanaMs = 60 * 1000, ahora } = {}) {
  const limitador = crearLimitador({ max, ventanaMs, ahora });
  const barrido = setInterval(() => limitador.limpiar(), 5 * 60 * 1000);
  if (barrido.unref) barrido.unref();
  const middleware = (req, res, next) => {
    const estado = limitador.registrar(ipDe(req));
    if (estado.bloqueado) return responder429(res, estado, "Demasiadas peticiones, espera un momento");
    next();
  };
  middleware.limitador = limitador;
  return middleware;
}

// Fuerza bruta: cuenta SOLO los intentos fallidos (401) por IP+correo y por IP.
// Pasado el tope, bloquea ese correo desde esa IP hasta que venza la ventana.
// Un inicio correcto reinicia el contador de esa pareja.
function limitarLogin({
  maxPorCuenta = env.LOGIN_MAX_INTENTOS,
  maxPorIp = env.LOGIN_MAX_INTENTOS_IP,
  ventanaMs = env.LOGIN_VENTANA_MIN * 60 * 1000,
  ahora,
} = {}) {
  const porCuenta = crearLimitador({ max: maxPorCuenta, ventanaMs, ahora });
  const porIp = crearLimitador({ max: maxPorIp, ventanaMs, ahora });
  const barrido = setInterval(() => { porCuenta.limpiar(); porIp.limpiar(); }, 5 * 60 * 1000);
  if (barrido.unref) barrido.unref();

  const middleware = (req, res, next) => {
    const ip = ipDe(req);
    const correo = String((req.body && req.body.correo) || "").toLowerCase();
    const clave = `${ip}|${correo}`;
    const a = porCuenta.consultar(clave);
    const b = porIp.consultar(ip);
    if (a.bloqueado || b.bloqueado) {
      return responder429(res, a.bloqueado ? a : b, "Demasiados intentos fallidos, espera unos minutos");
    }
    res.once("finish", () => {
      if (res.statusCode === 401) {
        porCuenta.registrar(clave);
        porIp.registrar(ip);
      } else if (res.statusCode === 200) {
        porCuenta.reiniciar(clave);
      }
    });
    next();
  };
  middleware.porCuenta = porCuenta;
  middleware.porIp = porIp;
  return middleware;
}

// Tope de creacion de cuentas por IP.
function limitarRegistro({ max = env.REGISTRO_MAX_POR_HORA, ventanaMs = 60 * 60 * 1000, ahora } = {}) {
  const limitador = crearLimitador({ max, ventanaMs, ahora });
  const middleware = (req, res, next) => {
    const estado = limitador.registrar(ipDe(req));
    if (estado.bloqueado) return responder429(res, estado, "Demasiados registros desde esta red, intenta más tarde");
    next();
  };
  middleware.limitador = limitador;
  return middleware;
}

function rutaNoEncontrada(req, res) {
  res.status(404).json({ error: "Ruta no encontrada" });
}

// Ultimo middleware: errores como JSON, sin rastros internos (stack, SQL, rutas).
// eslint-disable-next-line no-unused-vars
function manejarErrores(error, req, res, next) {
  if (res.headersSent) return next(error);
  const estado = error.status || error.statusCode;
  if (error.type === "entity.too.large" || estado === 413) {
    return res.status(413).json({ error: "El cuerpo de la petición es demasiado grande" });
  }
  if (error.type === "entity.parse.failed" || error instanceof SyntaxError) {
    return res.status(400).json({ error: "El cuerpo no es un JSON válido" });
  }
  if (estado && estado >= 400 && estado < 500) {
    return res.status(estado).json({ error: "Petición no válida" });
  }
  console.error("Error no controlado:", error);
  res.status(500).json({ error: "Error interno del servidor" });
}

module.exports = {
  cabecerasSeguras,
  limitarPeticiones,
  limitarLogin,
  limitarRegistro,
  rutaNoEncontrada,
  manejarErrores,
};
