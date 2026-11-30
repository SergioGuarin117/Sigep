const express = require("express");
const ipsController = require("../controllers/ipsController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { validarIdParam } = require("../middlewares/validacion");
const v = require("../middlewares/validarIps");
const { ROLES } = require("../constants/roles");

const router = express.Router();
const soloCoordinador = permitirRoles(ROLES.COORDINADOR_MUNICIPAL);
const idIps = validarIdParam("id", "El id de la IPS");
const idItem = validarIdParam("itemId", "El id del registro");

router.use(verificarToken);

router.get("/", v.validarFiltros, ipsController.listar);
router.get("/:id", idIps, ipsController.obtener);
router.post("/", soloCoordinador, v.validarCreacion, ipsController.crear);
router.patch("/:id", soloCoordinador, idIps, v.validarCambios, ipsController.actualizar);

router.put("/:id/camas", idIps, v.permitirEdicionIps, v.validarCama, ipsController.guardarCama);
router.put("/:id/inventario", idIps, v.permitirEdicionIps, v.validarInventario, ipsController.guardarInventario);
router.put("/:id/personal", idIps, v.permitirEdicionIps, v.validarPersonal, ipsController.guardarPersonal);
router.delete("/:id/inventario/:itemId", idIps, idItem, v.permitirEdicionIps, ipsController.eliminarInventario);
router.delete("/:id/personal/:itemId", idIps, idItem, v.permitirEdicionIps, ipsController.eliminarPersonal);

module.exports = router;
