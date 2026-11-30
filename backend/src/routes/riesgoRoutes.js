const express = require("express");
const riesgoController = require("../controllers/riesgoController");
const { verificarToken } = require("../middlewares/authMiddleware");

const router = express.Router();
router.use(verificarToken);

// Resumen del riesgo de todos los albergues activos.
router.get("/albergues", riesgoController.resumen);

module.exports = router;
