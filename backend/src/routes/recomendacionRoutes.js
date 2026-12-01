const express = require("express");
const controlador = require("../controllers/recomendacionController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { validarIdParam } = require("../middlewares/validacion");
const v = require("../middlewares/validarRecomendaciones");
const { ROLES } = require("../constants/roles");

const router = express.Router();
const lectura = permitirRoles(ROLES.COORDINADOR_MUNICIPAL, ROLES.MEDICO_TRIAGE, ROLES.DIRECTOR_IPS);
const coordinador = permitirRoles(ROLES.COORDINADOR_MUNICIPAL);

router.use(verificarToken);

router.get("/", lectura, v.validarFiltros, controlador.listar);
router.post("/generar", coordinador, controlador.generar);
router.patch("/:id/estado", coordinador, validarIdParam("id", "El id de la recomendación"), v.validarDecision, controlador.decidir);

module.exports = router;
