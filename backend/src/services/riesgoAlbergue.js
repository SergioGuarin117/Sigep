// SERVICIO PURO: riesgo sanitario de un albergue a partir del ultimo registro
// de factores (agua, hacinamiento, desechos) y su ocupacion. Sin BD ni HTTP.
const VALOR = { bajo: 0, medio: 1, alto: 2 };
const NIVELES_FACTOR = Object.keys(VALOR);
const HORAS_VIGENCIA = 72;
const FACTORES = {
  calidad_agua: "Calidad del agua",
  hacinamiento: "Hacinamiento",
  manejo_desechos: "Manejo de desechos",
};

/** Hacinamiento deducido de la ocupacion: >=100% alto, >=80% medio. */
function hacinamientoPorOcupacion(personas, capacidad) {
  if (!capacidad || capacidad <= 0 || personas == null) return "bajo";
  const ratio = personas / capacidad;
  if (ratio >= 1) return "alto";
  if (ratio >= 0.8) return "medio";
  return "bajo";
}

function mayor(a, b) {
  return VALOR[a] >= VALOR[b] ? a : b;
}

/**
 * @param {{registro: object|null, capacidad?: number, personas?: number, ahora?: Date}} p
 * @returns {{nivel: "bajo"|"medio"|"alto"|"sin_datos", puntaje: number|null,
 *            factores: object|null, motivos: string[], desactualizado: boolean}}
 */
function calcularRiesgoAlbergue({ registro, capacidad, personas, ahora = new Date() } = {}) {
  if (!registro) {
    return { nivel: "sin_datos", puntaje: null, factores: null, motivos: ["Sin factores de riesgo registrados"], desactualizado: false };
  }

  const porOcupacion = hacinamientoPorOcupacion(personas, capacidad);
  const factores = {
    calidad_agua: registro.calidad_agua,
    hacinamiento: mayor(registro.hacinamiento, porOcupacion),
    manejo_desechos: registro.manejo_desechos,
  };

  const valores = Object.values(factores).map((n) => VALOR[n]);
  const puntaje = valores.reduce((a, b) => a + b, 0);
  const altos = valores.filter((v) => v === 2).length;

  let nivel = "bajo";
  if (altos >= 2 || puntaje >= 4) nivel = "alto";
  else if (altos === 1 || puntaje >= 2) nivel = "medio";

  const motivos = [];
  for (const [clave, etiqueta] of Object.entries(FACTORES)) {
    if (factores[clave] !== "bajo") motivos.push(`${etiqueta}: ${factores[clave]}`);
  }
  if (factores.hacinamiento !== registro.hacinamiento) {
    motivos.push("Hacinamiento elevado por ocupación del albergue");
  }

  const horas = (ahora - new Date(registro.registrado_en)) / 36e5;
  const desactualizado = horas > HORAS_VIGENCIA;
  if (desactualizado) motivos.push(`Registro con más de ${HORAS_VIGENCIA} horas de antigüedad`);

  return { nivel, puntaje, factores, motivos, desactualizado };
}

module.exports = { calcularRiesgoAlbergue, hacinamientoPorOcupacion, NIVELES_FACTOR, HORAS_VIGENCIA };
