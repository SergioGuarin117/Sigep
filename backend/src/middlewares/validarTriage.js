// MIDDLEWARES: validan los cuerpos y filtros de las rutas de triage.
const {
  validarCampos,
  leerPaginacion,
  enteroPositivo,
} = require("./validacion");
const { NIVELES } = require("../services/triageReglas");

const MAXIMO_SINTOMAS = 20;

const ESQUEMA_EVALUACION = {
  frecuencia_cardiaca: { tipo: "entero", min: 0, max: 300 },
  frecuencia_respiratoria: { tipo: "entero", min: 0, max: 100 },
  presion_sistolica: { tipo: "entero", min: 0, max: 300 },
  presion_diastolica: { tipo: "entero", min: 0, max: 200 },
  temperatura: { tipo: "numero", min: 25, max: 45 },
  saturacion_oxigeno: { tipo: "entero", min: 0, max: 100 },
  conciencia: { tipo: "enum", valores: ["alerta", "voz", "dolor", "inconsciente"], noNulo: true },
  sindrome: {
    tipo: "enum",
    valores: ["febril", "gastrointestinal", "respiratorio", "trauma", "otro"],
    noNulo: true,
  },
  estado_clinico: { tipo: "enum", valores: ["estable", "observacion", "grave", "critico"], noNulo: true },
  requiere_traslado: { tipo: "booleano", noNulo: true },
  notas: { tipo: "texto", max: 2000 },
};

// Una evaluacion hecha sin conexion llega despues: conserva la hora en que se tomaron los signos.
const DIAS_MAXIMOS_ATRASO = 30;
// Un reloj del telefono adelantado no debe hacer perder datos clinicos: hasta 24 h al futuro se recorta a "ahora".
const TOLERANCIA_RELOJ_MS = 24 * 3600 * 1000;

function leerEvaluadoEn(valor, ahora = Date.now()) {
  if (typeof valor !== "string" || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(valor)) {
    return { error: "evaluado_en debe ser una fecha y hora ISO 8601" };
  }
  const ms = Date.parse(valor);
  if (Number.isNaN(ms)) return { error: "evaluado_en no es una fecha válida" };
  if (ms > ahora + TOLERANCIA_RELOJ_MS) return { error: "evaluado_en no puede estar en el futuro" };
  if (ms > ahora) return { valor: new Date(ahora).toISOString() };
  if (ms < ahora - DIAS_MAXIMOS_ATRASO * 86400000) {
    return { error: `evaluado_en no puede tener más de ${DIAS_MAXIMOS_ATRASO} días de antigüedad` };
  }
  return { valor: new Date(ms).toISOString() };
}

function validarEvaluacion(req, res, next) {
  const cuerpo = req.body || {};
  // sintomas es una lista de textos cortos; evaluado_en una fecha: se validan aparte del resto de campos.
  const { sintomas, evaluado_en: evaluadoEn, ...resto } = cuerpo;
  if (evaluadoEn !== undefined && evaluadoEn !== null) {
    const f = leerEvaluadoEn(evaluadoEn);
    if (f.error) return res.status(400).json({ error: f.error });
    req.evaluadoEn = f.valor;
  } else {
    req.evaluadoEn = null;
  }
  const { datos, error } = validarCampos(resto, ESQUEMA_EVALUACION);
  if (error) return res.status(400).json({ error });

  if (sintomas !== undefined) {
    const valida =
      Array.isArray(sintomas) &&
      sintomas.length <= MAXIMO_SINTOMAS &&
      sintomas.every((s) => typeof s === "string" && s.trim() !== "" && s.length <= 60);
    if (!valida) {
      return res.status(400).json({
        error: `sintomas debe ser una lista de hasta ${MAXIMO_SINTOMAS} textos de máximo 60 caracteres`,
      });
    }
    datos.sintomas = [...new Set(sintomas.map((s) => s.trim()))];
  }

  if (
    datos.presion_sistolica != null &&
    datos.presion_diastolica != null &&
    datos.presion_diastolica > datos.presion_sistolica
  ) {
    return res.status(400).json({ error: "presion_diastolica no puede ser mayor que la sistólica" });
  }

  req.datos = datos;
  next();
}

function validarConfirmacion(req, res, next) {
  const { datos, error } = validarCampos(req.body || {}, {
    nivel_final: { tipo: "enum", valores: NIVELES, requerido: true },
  });
  if (error) return res.status(400).json({ error });
  req.datos = datos;
  next();
}

function validarFiltrosPendientes(req, res, next) {
  const pagina = leerPaginacion(req.query);
  let albergue;
  if (req.query.albergue_id !== undefined) {
    albergue = Number(req.query.albergue_id);
    if (!enteroPositivo(albergue)) {
      return res.status(400).json({ error: "albergue_id debe ser un número entero" });
    }
  }
  if (pagina.error) return res.status(400).json({ error: pagina.error });
  req.filtros = {
    albergue_id: albergue,
    limite: pagina.limite,
    desplazamiento: pagina.desplazamiento,
  };
  next();
}

module.exports = { leerEvaluadoEn, validarEvaluacion, validarConfirmacion, validarFiltrosPendientes };
