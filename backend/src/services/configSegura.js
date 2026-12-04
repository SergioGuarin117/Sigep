// SERVICIO: revisa la configuracion de seguridad al arrancar.
// Sin JWT_SECRET los tokens no se pueden firmar: el servidor no debe arrancar.
const SECRETOS_DEBILES = ["secret", "secreto", "changeme", "cambiar", "password", "12345678", "jwt_secret"];

function revisarConfiguracion({ JWT_SECRET }) {
  const errores = [];
  const avisos = [];
  if (!JWT_SECRET) {
    errores.push("Falta JWT_SECRET en backend/.env: sin él no se pueden firmar sesiones.");
  } else {
    if (JWT_SECRET.length < 32) {
      avisos.push("JWT_SECRET tiene menos de 32 caracteres; usa uno largo y aleatorio.");
    }
    if (SECRETOS_DEBILES.includes(JWT_SECRET.toLowerCase())) {
      avisos.push("JWT_SECRET es un valor de ejemplo; cámbialo antes de usar datos reales.");
    }
  }
  return { errores, avisos };
}

module.exports = { revisarConfiguracion };
