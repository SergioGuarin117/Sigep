const express = require("express");
const reporteController = require("../controllers/reporteController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { auditar } = require("../middlewares/auditoria");
const v = require("../middlewares/validarReportes");

const router = express.Router();
router.use(verificarToken);

// Balance de situacion (JSON) y exportaciones (JSON o CSV con ?formato=csv).
router.get("/resumen", v.permisoReporte("resumen"), v.validarResumen, reporteController.resumen);
router.get("/casos", v.permisoReporte("casos"), v.validarExportacion, auditar("exportacion", "evaluaciones_triage", () => null), reporteController.casos);
router.get("/alertas", v.permisoReporte("alertas"), v.validarExportacion, reporteController.alertas);

module.exports = router;
