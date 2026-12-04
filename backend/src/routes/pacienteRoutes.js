const express = require("express");
const pacienteController = require("../controllers/pacienteController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { validarIdParam } = require("../middlewares/validacion");
const {
  validarFiltrosPacientes,
  validarCreacionPaciente,
  validarCambiosPaciente,
} = require("../middlewares/validarCenso");
const { validarRegistro, validarTipo } = require("../middlewares/validarHistoria");
const triageController = require("../controllers/triageController");
const { validarEvaluacion } = require("../middlewares/validarTriage");
const { ROLES_CENSO } = require("../constants/roles");
const { auditar } = require("../middlewares/auditoria");
const { claveIdempotencia } = require("../middlewares/idempotencia");

const router = express.Router();
const idPaciente = validarIdParam("id", "El id del paciente");

// Datos de salud de personas: el director de IPS no accede al censo individual.
router.use(verificarToken, permitirRoles(...ROLES_CENSO));

router.get("/", validarFiltrosPacientes, auditar("consulta", "pacientes", () => null), pacienteController.listar);
router.get("/:id", idPaciente, auditar("consulta", "pacientes"), pacienteController.obtener);
router.post(
  "/",
  claveIdempotencia,
  validarCreacionPaciente,
  auditar("creacion", "pacientes", (req, cuerpo) => cuerpo && cuerpo.paciente && cuerpo.paciente.id),
  pacienteController.crear
);
router.patch("/:id", idPaciente, validarCambiosPaciente, auditar("edicion", "pacientes"), pacienteController.actualizar);

// Triage del paciente. Va ANTES de la ruta generica /:id/:tipo de la historia clinica.
router.post(
  "/:id/triage",
  idPaciente,
  claveIdempotencia,
  validarEvaluacion,
  auditar("creacion", "evaluaciones_triage", (req, cuerpo) => cuerpo && cuerpo.evaluacion && cuerpo.evaluacion.id),
  triageController.evaluar
);
router.get("/:id/triage", idPaciente, auditar("consulta", "pacientes"), triageController.historial);

// Historia clinica: /api/pacientes/:id/(morbilidades|medicamentos|vacunas)
router.post("/:id/:tipo", idPaciente, validarRegistro, auditar("edicion", "pacientes"), pacienteController.agregarHistoria);
router.delete(
  "/:id/:tipo/:itemId",
  idPaciente,
  validarIdParam("itemId", "El id del registro"),
  validarTipo,
  permitirRoles(...pacienteController.ROLES_CIERRE),
  auditar("edicion", "pacientes"),
  pacienteController.eliminarHistoria
);

module.exports = router;
