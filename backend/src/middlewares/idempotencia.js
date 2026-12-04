// MIDDLEWARE: lee la cabecera opcional Idempotency-Key (un UUID que genera la app por cada envio).
// Con la misma clave, repetir la peticion devuelve lo ya creado en vez de duplicarlo.
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function claveIdempotencia(req, res, next) {
  const valor = req.headers["idempotency-key"];
  if (valor === undefined) {
    req.claveCliente = null;
    return next();
  }
  if (typeof valor !== "string" || !UUID.test(valor)) {
    return res.status(400).json({ error: "Idempotency-Key debe ser un UUID" });
  }
  req.claveCliente = valor.toLowerCase();
  next();
}

// ¿El error de la BD es el choque con el indice de la clave? (otro envio igual llego primero)
function esChoqueDeClave(error, indice) {
  return error && error.code === "23505" && (error.constraint === indice || String(error.message).includes(indice));
}

module.exports = { claveIdempotencia, esChoqueDeClave, UUID };
