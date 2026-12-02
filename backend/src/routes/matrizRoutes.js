const express = require("express");
const matrizController = require("../controllers/matrizController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { ROLES } = require("../constants/roles");

const router = express.Router();
router.use(verificarToken);

// Demanda de camas de los albergues frente a la capacidad de la red asistencial.
router.get("/", permitirRoles(ROLES.COORDINADOR_MUNICIPAL, ROLES.MEDICO_TRIAGE, ROLES.DIRECTOR_IPS), matrizController.obtener);

module.exports = router;
