// Punto unico donde se montan todas las rutas de la API.
const express = require("express");
const authRoutes = require("./authRoutes");
const usuarioRoutes = require("./usuarioRoutes");
const albergueRoutes = require("./albergueRoutes");
const grupoFamiliarRoutes = require("./grupoFamiliarRoutes");
const alertaRoutes = require("./alertaRoutes");
const ipsRoutes = require("./ipsRoutes");
const riesgoRoutes = require("./riesgoRoutes");
const matrizRoutes = require("./matrizRoutes");
const recomendacionRoutes = require("./recomendacionRoutes");
const reporteRoutes = require("./reporteRoutes");
const triageRoutes = require("./triageRoutes");
const pacienteRoutes = require("./pacienteRoutes");
const auditoriaRoutes = require("./auditoriaRoutes");
const healthRoutes = require("./healthRoutes");

const router = express.Router();

router.use("/api/auth", authRoutes);
router.use("/api/usuarios", usuarioRoutes);
router.use("/api/albergues", albergueRoutes);
router.use("/api/grupos-familiares", grupoFamiliarRoutes);
router.use("/api/pacientes", pacienteRoutes);
router.use("/api/alertas", alertaRoutes);
router.use("/api/ips", ipsRoutes);
router.use("/api/riesgo", riesgoRoutes);
router.use("/api/matriz", matrizRoutes);
router.use("/api/recomendaciones", recomendacionRoutes);
router.use("/api/reportes", reporteRoutes);
router.use("/api/triage", triageRoutes);
router.use("/api/auditoria", auditoriaRoutes);
router.use("/", healthRoutes);

module.exports = router;
