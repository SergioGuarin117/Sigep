const express = require("express");
const routes = require("./routes");
const env = require("./config/env");
const {
  cabecerasSeguras,
  limitarPeticiones,
  rutaNoEncontrada,
  manejarErrores,
} = require("./middlewares/seguridad");

const app = express();

app.disable("x-powered-by");
if (env.TRUST_PROXY > 0) app.set("trust proxy", env.TRUST_PROXY);
app.use(cabecerasSeguras);
app.use(limitarPeticiones());
app.use(express.json({ limit: env.CUERPO_MAX }));
app.use(routes);
app.use(rutaNoEncontrada);
app.use(manejarErrores);

module.exports = app;
