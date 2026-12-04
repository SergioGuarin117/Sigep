// MIDDLEWARE: deja huella de quien accede a datos de salud (Habeas Data, Ley 1581 de 2012).
// Se pone DESPUES de verificarToken/permitirRoles/validaciones y ANTES del controlador:
//   router.get("/:id", idPaciente, auditar("consulta", "pacientes"), controlador)
// Registra solo los accesos que se concretaron (respuesta < 400), al terminar la respuesta, y
// nunca rompe la peticion: si la bitacora falla, el error queda en el log del servidor.
const auditoriaModel = require("../models/auditoriaModel");

// Por defecto la entidad afectada es el :id de la ruta. Para altas se pasa un extractor
// que lee el id del cuerpo de la respuesta: (req, cuerpo) => cuerpo.paciente.id
function idPorDefecto(req) {
  const id = Number(req.params && req.params.id);
  return Number.isInteger(id) && id > 0 ? id : null;
}

function enteroOpcional(valor) {
  const n = Number(valor);
  return Number.isInteger(n) && n > 0 ? n : null;
}

function auditar(accion, entidad, extraerId = idPorDefecto, { registrar = auditoriaModel.registrar } = {}) {
  if (!auditoriaModel.ACCIONES.includes(accion)) {
    throw new Error(`auditar: accion desconocida "${accion}"`); // falla al arrancar, no en produccion
  }
  return (req, res, next) => {
    let cuerpo;
    const jsonOriginal = res.json;
    res.json = function (datos) {
      cuerpo = datos;
      return jsonOriginal.call(this, datos);
    };
    res.once("finish", () => {
      if (res.statusCode >= 400 || !req.usuario) return;
      let entidadId = null;
      try {
        entidadId = enteroOpcional(extraerId(req, cuerpo));
      } catch {
        entidadId = null;
      }
      Promise.resolve(
        registrar({
          usuarioId: req.usuario.id,
          accion,
          entidad,
          entidadId,
          ip: String(req.ip || "").slice(0, 45) || null,
        })
      ).catch((error) => console.error("No se pudo registrar la auditoría:", error.message));
    });
    next();
  };
}

module.exports = { auditar, idPorDefecto };
