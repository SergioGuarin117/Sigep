const app = require("./src/app");
const env = require("./src/config/env");
const { revisarConfiguracion } = require("./src/services/configSegura");
const { iniciarTareaBrotes } = require("./src/services/tareaBrotes");

const { errores, avisos } = revisarConfiguracion(env);
avisos.forEach((aviso) => console.warn(`Aviso de seguridad: ${aviso}`));
if (errores.length) {
  errores.forEach((error) => console.error(`Configuración inválida: ${error}`));
  process.exit(1);
}

app.listen(env.PORT, "0.0.0.0", () => {
  console.log(`Servidor SIGEP escuchando en el puerto ${env.PORT}`);
  if (iniciarTareaBrotes()) console.log("Detección periódica de brotes activa");
});
