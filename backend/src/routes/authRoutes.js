const express = require("express");
const authController = require("../controllers/authController");
const { verificarToken } = require("../middlewares/authMiddleware");
const { validarRegistro, validarLogin } = require("../middlewares/validarAuth");
const { limitarLogin, limitarRegistro } = require("../middlewares/seguridad");

const router = express.Router();

router.post("/register", limitarRegistro(), validarRegistro, authController.register);
router.post("/login", validarLogin, limitarLogin(), authController.login);
router.get("/yo", verificarToken, authController.yo);

module.exports = router;
