const app = require("./src/app");
const { PORT } = require("./src/config/env");
const { iniciarTareaBrotes } = require("./src/services/tareaBrotes");

app.listen(PORT, "0.0.0.0", () => {
  console.log(`Servidor SIGEP escuchando en el puerto ${PORT}`);
  if (iniciarTareaBrotes()) console.log("Detección periódica de brotes activa");
});
