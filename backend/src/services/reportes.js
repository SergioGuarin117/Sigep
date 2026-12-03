// SERVICIO: logica pura de los reportes (CSV, series diarias, edades). No toca la BD ni HTTP.

const BOM = "﻿"; // Excel abre el CSV en UTF-8 solo si empieza con BOM.

// Una celda que empieza con = + - @ (o tab/CR) se interpreta como formula en Excel/Sheets.
// Se antepone una comilla simple para que quede como texto (inyeccion de formulas).
function protegerFormula(texto) {
  return /^[=+\-@\t\r]/.test(texto) ? `'${texto}` : texto;
}

function aTexto(valor) {
  if (valor === null || valor === undefined) return "";
  if (valor instanceof Date) return valor.toISOString();
  if (typeof valor === "object") return JSON.stringify(valor);
  return String(valor);
}

function celdaCsv(valor) {
  let texto = aTexto(valor);
  if (typeof valor === "string") texto = protegerFormula(texto);
  return /[",\r\n;]/.test(texto) ? `"${texto.replace(/"/g, '""')}"` : texto;
}

// columnas: [{ clave, titulo }]. Las filas son objetos. Separador coma, saltos CRLF (RFC 4180).
function aCsv(columnas, filas) {
  const encabezado = columnas.map((c) => celdaCsv(c.titulo)).join(",");
  const cuerpo = filas.map((fila) => columnas.map((c) => celdaCsv(fila[c.clave])).join(","));
  return BOM + [encabezado, ...cuerpo].join("\r\n") + "\r\n";
}

const FORMATOS = Object.freeze(["json", "csv"]);

// Edad en anios cumplidos a la fecha `ahora`. Devuelve null si no hay fecha o es futura.
function edadEnAnios(fechaNacimiento, ahora = new Date()) {
  if (!fechaNacimiento) return null;
  const f = new Date(`${String(fechaNacimiento).slice(0, 10)}T00:00:00Z`);
  if (Number.isNaN(f.getTime()) || f > ahora) return null;
  let edad = ahora.getUTCFullYear() - f.getUTCFullYear();
  const antes =
    ahora.getUTCMonth() < f.getUTCMonth() ||
    (ahora.getUTCMonth() === f.getUTCMonth() && ahora.getUTCDate() < f.getUTCDate());
  if (antes) edad -= 1;
  return edad;
}

// Rango AAAA-MM-DD inclusivo con `dias` dias que termina en `hoy` (AAAA-MM-DD).
function rangoUltimosDias(hoy, dias) {
  const fin = new Date(`${hoy}T00:00:00Z`);
  const inicio = new Date(fin.getTime() - (dias - 1) * 86400000);
  return { desde: inicio.toISOString().slice(0, 10), hasta: hoy };
}

// Serie con un punto por dia (ceros incluidos) a partir de filas { dia: 'AAAA-MM-DD', casos }.
function serieDiaria(desde, hasta, filas) {
  const porDia = new Map(filas.map((f) => [String(f.dia).slice(0, 10), Number(f.casos)]));
  const serie = [];
  const fin = new Date(`${hasta}T00:00:00Z`).getTime();
  for (let t = new Date(`${desde}T00:00:00Z`).getTime(); t <= fin; t += 86400000) {
    const dia = new Date(t).toISOString().slice(0, 10);
    serie.push({ dia, casos: porDia.get(dia) || 0 });
  }
  return serie;
}

// Nombre de archivo seguro para Content-Disposition.
function nombreArchivo(conjunto, formato, fecha = new Date()) {
  return `sigep-${conjunto}-${fecha.toISOString().slice(0, 10)}.${formato}`;
}

const COLUMNAS_CASOS = Object.freeze([
  { clave: "numero", titulo: "numero" },
  { clave: "albergue", titulo: "albergue" },
  { clave: "sexo", titulo: "sexo" },
  { clave: "edad", titulo: "edad_anios" },
  { clave: "gestante", titulo: "gestante" },
  { clave: "estado", titulo: "estado" },
  { clave: "nivel", titulo: "nivel_triage" },
  { clave: "sindrome", titulo: "sindrome" },
  { clave: "estado_clinico", titulo: "estado_clinico" },
  { clave: "requiere_traslado", titulo: "requiere_traslado" },
  { clave: "registrado_en", titulo: "registrado_en" },
  { clave: "evaluado_en", titulo: "ultima_evaluacion" },
]);

const COLUMNAS_ALERTAS = Object.freeze([
  { clave: "id", titulo: "id" },
  { clave: "albergue", titulo: "albergue" },
  { clave: "sindrome", titulo: "sindrome" },
  { clave: "nivel", titulo: "nivel" },
  { clave: "estado", titulo: "estado" },
  { clave: "titulo", titulo: "titulo" },
  { clave: "casos_detectados", titulo: "casos_detectados" },
  { clave: "riesgo_ia", titulo: "riesgo_ia" },
  { clave: "origen", titulo: "origen" },
  { clave: "creada_en", titulo: "creada_en" },
  { clave: "actualizado_en", titulo: "actualizado_en" },
]);

module.exports = {
  FORMATOS,
  COLUMNAS_CASOS,
  COLUMNAS_ALERTAS,
  aCsv,
  celdaCsv,
  edadEnAnios,
  rangoUltimosDias,
  serieDiaria,
  nombreArchivo,
};
