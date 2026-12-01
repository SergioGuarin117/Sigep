const express = require("express");
const alertaController = require("../controllers/alertaController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { validarIdParam } = require("../middlewares/validacion");
const v = require("../middlewares/validarAlertas");
const { ROLES } = require("../constants/roles");

const router = express.Router();
const gestoresDeteccion = permitirRoles(ROLES.COORDINADOR_MUNICIPAL, ROLES.MEDICO_TRIAGE);
const idAlerta = validarIdParam("id", "El id de la alerta");

router.use(verificarToken);

router.get("/", v.validarFiltros, alertaController.listar);
router.post("/", v.validarCreacion, alertaController.crear);

// Deteccion automatica de brotes (rutas fijas antes de /:id).
router.get("/deteccion", gestoresDeteccion, alertaController.estadoDeteccion);
router.post("/detectar", permitirRoles(ROLES.COORDINADOR_MUNICIPAL), alertaController.detectar);

router.get("/:id", idAlerta, alertaController.obtener);
router.patch("/:id/estado", idAlerta, v.validarCambioEstado, alertaController.cambiarEstado);

module.exports = router;
