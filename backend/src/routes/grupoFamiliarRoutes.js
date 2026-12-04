const express = require("express");
const grupoController = require("../controllers/grupoFamiliarController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { validarIdParam } = require("../middlewares/validacion");
const {
  validarFiltrosGrupos,
  validarCreacionGrupo,
  validarCambiosGrupo,
} = require("../middlewares/validarCenso");
const { auditar } = require("../middlewares/auditoria");
const { ROLES_CENSO } = require("../constants/roles");

const router = express.Router();
const idGrupo = validarIdParam("id", "El id del grupo familiar");

// Datos de salud de personas: el director de IPS no accede al censo individual.
router.use(verificarToken, permitirRoles(...ROLES_CENSO));

router.get("/", validarFiltrosGrupos, auditar("consulta", "grupos_familiares", () => null), grupoController.listar);
router.get("/:id", idGrupo, auditar("consulta", "grupos_familiares"), grupoController.obtener);
router.post(
  "/",
  validarCreacionGrupo,
  auditar("creacion", "grupos_familiares", (req, cuerpo) => cuerpo && cuerpo.grupo && cuerpo.grupo.id),
  grupoController.crear
);
router.patch("/:id", idGrupo, validarCambiosGrupo, auditar("edicion", "grupos_familiares"), grupoController.actualizar);

module.exports = router;
