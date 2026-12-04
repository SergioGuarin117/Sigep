const express = require("express");
const auditoriaController = require("../controllers/auditoriaController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { validarFiltros, validarResumen } = require("../middlewares/validarAuditoria");
const { ROLES } = require("../constants/roles");

const router = express.Router();

// La bitacora es solo del coordinador municipal y es de solo lectura por la API.
router.use(verificarToken, permitirRoles(ROLES.COORDINADOR_MUNICIPAL));

router.get("/", validarFiltros, auditoriaController.listar);
router.get("/resumen", validarResumen, auditoriaController.resumen);

module.exports = router;
