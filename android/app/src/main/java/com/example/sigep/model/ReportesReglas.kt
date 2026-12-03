package com.example.sigep.model

import java.text.Normalizer

// Reglas puras (sin Android) de los reportes: permisos, nombres de archivo, textos del informe y paginacion del PDF.

enum class ConjuntoReporte(val valor: String, val etiqueta: String, val detalle: String) {
    CASOS("casos", "Casos (anónimo)", "Sexo, edad, triage y síndrome · sin nombres"),
    ALERTAS("alertas", "Alertas epidemiológicas", "Nivel, estado, casos y riesgo de la IA")
}

enum class FormatoReporte(val valor: String, val extension: String, val mime: String) {
    CSV("csv", "csv", "text/csv"),
    JSON("json", "json", "application/json")
}

/** Ven la pestaña de reportes con datos del servidor (igual que la API: coordinador, admin de albergue y director). */
fun puedeVerReportes(rol: Rol): Boolean =
    rol == Rol.COORDINADOR_MUNICIPAL || rol == Rol.ADMIN_ALBERGUE || rol == Rol.DIRECTOR_IPS

/** Que archivos puede descargar cada rol. El director no recibe casos: solo alertas. */
fun conjuntosExportables(rol: Rol): List<ConjuntoReporte> = when (rol) {
    Rol.COORDINADOR_MUNICIPAL, Rol.ADMIN_ALBERGUE -> listOf(ConjuntoReporte.CASOS, ConjuntoReporte.ALERTAS)
    Rol.DIRECTOR_IPS -> listOf(ConjuntoReporte.ALERTAS)
    else -> emptyList()
}

/** `fechaIso` es AAAA-MM-DD. Solo deja letras, numeros y guiones: el nombre acaba en el sistema de archivos. */
fun nombreArchivoReporte(base: String, extension: String, fechaIso: String): String {
    fun limpio(t: String) = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^a-z0-9-]+"), "-")
        .trim('-')
    return "sigep-${limpio(base)}-${limpio(fechaIso)}.${limpio(extension)}"
}

private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private val INICIALES_DIA = listOf("L", "M", "M", "J", "V", "S", "D")

private fun partesFecha(iso: String?): Triple<Int, Int, Int>? {
    val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(iso.orEmpty()) ?: return null
    val (a, mes, d) = m.destructured
    val y = a.toInt(); val mm = mes.toInt(); val dd = d.toInt()
    return if (mm in 1..12 && dd in 1..31) Triple(y, mm, dd) else null
}

/** 0 = lunes … 6 = domingo (algoritmo de Sakamoto; sin java.time, que exige API 26). */
fun diaSemana(iso: String?): Int? {
    val (y0, m, d) = partesFecha(iso) ?: return null
    val tabla = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)
    val y = if (m < 3) y0 - 1 else y0
    val domingoCero = (y + y / 4 - y / 100 + y / 400 + tabla[m - 1] + d) % 7
    return (domingoCero + 6) % 7
}

/** Letra del dia de la semana para el grafico de barras; "" si la fecha no es valida. */
fun inicialDia(iso: String?): String = diaSemana(iso)?.let { INICIALES_DIA[it] } ?: ""

/** "27 nov"; si la fecha no es valida devuelve el texto tal cual (o "—"). */
fun fechaCorta(iso: String?): String {
    val (_, m, d) = partesFecha(iso) ?: return iso?.takeIf { it.isNotBlank() } ?: "—"
    return "$d ${MESES[m - 1]}"
}

/** Altura de una barra: minimo visible para 0 casos y proporcional al maximo del periodo. */
fun alturaBarra(casos: Int, maximo: Int, minimo: Float = 6f, rango: Float = 90f): Float =
    minimo + rango * casos.coerceAtLeast(0) / maximo.coerceAtLeast(1)

/** Porcentaje entero (redondeado) de `parte` sobre `total`; 0 si no hay total. */
fun porcentajeDe(parte: Int, total: Int): Int =
    if (total <= 0) 0 else ((parte.coerceAtLeast(0) * 100.0) / total + 0.5).toInt().coerceIn(0, 100)

/** DATO es un elemento de lista (con viñeta); NOTA es texto suelto (alcance, período, aviso). */
enum class TipoLinea { TITULO, SUBTITULO, SECCION, DATO, NOTA }

data class LineaInforme(val tipo: TipoLinea, val texto: String)

private fun descripcionAlcance(alcance: String?) =
    if (alcance == "albergue") "Solo tu albergue" else "Toda la red de albergues"

/** Lineas del informe de situacion (para el PDF y para compartir como texto). Nunca incluye datos personales. */
fun lineasInforme(
    r: ResumenReporteRespuesta,
    generado: String,
    lugar: String = "San Miguel · Inundación",
    incluirDias: Boolean = true
): List<LineaInforme> {
    val c = r.casos
    val t = r.triage_activos
    val s = r.sindromes_activos
    val a = r.alertas
    val activas = a?.activas
    val totalActivas = (activas?.critica ?: 0) + (activas?.alta ?: 0) + (activas?.moderada ?: 0)
    val lineas = mutableListOf<LineaInforme>()
    fun agregar(tipo: TipoLinea, texto: String) { lineas += LineaInforme(tipo, texto) }

    agregar(TipoLinea.TITULO, "SIGEP · Resumen de situación")
    agregar(TipoLinea.SUBTITULO, lugar)
    agregar(TipoLinea.NOTA, "Alcance: ${descripcionAlcance(r.alcance)}")
    r.periodo?.let { p ->
        agregar(TipoLinea.NOTA, "Período: ${fechaCorta(p.desde)} – ${fechaCorta(p.hasta)} (${p.dias ?: 0} días)")
    }
    agregar(TipoLinea.NOTA, "Generado: $generado")

    agregar(TipoLinea.SECCION, "PACIENTES")
    agregar(TipoLinea.DATO, "Registrados: ${c?.registrados ?: 0} (activos ${c?.activos ?: 0}, dados de alta ${c?.cerrados ?: 0})")
    agregar(TipoLinea.DATO, "Nuevos en 24 h: ${c?.nuevos_24h ?: 0}")
    agregar(TipoLinea.DATO, "Nuevos en el período: ${c?.en_periodo ?: 0}")
    agregar(TipoLinea.DATO, "Sin evaluación clínica: ${c?.sin_evaluacion ?: 0}")
    agregar(TipoLinea.DATO, "Requieren traslado (activos): ${c?.requieren_traslado ?: 0}")

    agregar(TipoLinea.SECCION, "TRIAGE (CASOS ACTIVOS)")
    agregar(
        TipoLinea.DATO,
        "Rojo ${t?.rojo ?: 0} · Amarillo ${t?.amarillo ?: 0} · Verde ${t?.verde ?: 0} · Negro ${t?.negro ?: 0} · Sin nivel ${t?.sin_nivel ?: 0}"
    )

    agregar(TipoLinea.SECCION, "SÍNDROMES (CASOS ACTIVOS)")
    agregar(TipoLinea.DATO, "Febril: ${s?.febril ?: 0}")
    agregar(TipoLinea.DATO, "Diarreico agudo: ${s?.gastrointestinal ?: 0}")
    agregar(TipoLinea.DATO, "Respiratorio agudo: ${s?.respiratorio ?: 0}")
    agregar(TipoLinea.DATO, "Trauma o lesión: ${s?.trauma ?: 0}")
    agregar(TipoLinea.DATO, "Otro / sin clasificar: ${s?.otro ?: 0}")

    agregar(TipoLinea.SECCION, "ALERTAS")
    agregar(
        TipoLinea.DATO,
        "Activas: $totalActivas (Crítica ${activas?.critica ?: 0}, Alta ${activas?.alta ?: 0}, Moderada ${activas?.moderada ?: 0})"
    )
    agregar(TipoLinea.DATO, "Resueltas: ${a?.resueltas ?: 0}")

    val dias = c?.por_dia.orEmpty()
    if (incluirDias && dias.isNotEmpty()) {
        agregar(TipoLinea.SECCION, "CASOS NUEVOS POR DÍA")
        dias.forEach { agregar(TipoLinea.DATO, "${fechaCorta(it.dia)}: ${it.casos ?: 0}") }
    }
    agregar(TipoLinea.NOTA, "Este informe no incluye nombres ni documentos de pacientes.")
    return lineas
}

/** El mismo informe como texto plano (para el boton Compartir). */
fun textoInforme(lineas: List<LineaInforme>): String = buildString {
    lineas.forEach { l ->
        when (l.tipo) {
            TipoLinea.SECCION -> { appendLine(); appendLine(l.texto) }
            TipoLinea.DATO -> appendLine("- ${l.texto}")
            else -> appendLine(l.texto)
        }
    }
}.trim()

/** Alto (en puntos del PDF) que ocupa cada tipo de linea. Lo usan la paginacion y el dibujo, para que coincidan. */
fun alturaLinea(tipo: TipoLinea): Float = when (tipo) {
    TipoLinea.TITULO -> 29f
    TipoLinea.SUBTITULO -> 23f
    TipoLinea.SECCION -> 27f
    TipoLinea.DATO, TipoLinea.NOTA -> 19f
}

fun alturaDe(pagina: List<LineaInforme>): Float = pagina.sumOf { alturaLinea(it.tipo).toDouble() }.toFloat()

/**
 * Reparte las lineas en paginas de `alturaUtil` puntos como maximo (una linea sola siempre cabe). Un titulo de
 * seccion nunca queda solo al final de una pagina: pasa a la siguiente junto con su contenido.
 */
fun paginar(lineas: List<LineaInforme>, alturaUtil: Float): List<List<LineaInforme>> {
    val paginas = mutableListOf<List<LineaInforme>>()
    var actual = mutableListOf<LineaInforme>()
    var usado = 0f
    for (linea in lineas) {
        val alto = alturaLinea(linea.tipo)
        if (actual.isNotEmpty() && usado + alto > alturaUtil) {
            val huerfana = if (actual.last().tipo == TipoLinea.SECCION) actual.removeAt(actual.lastIndex) else null
            paginas += actual
            actual = mutableListOf()
            usado = 0f
            if (huerfana != null) { actual += huerfana; usado += alturaLinea(TipoLinea.SECCION) }
        }
        actual += linea
        usado += alto
    }
    if (actual.isNotEmpty()) paginas += actual
    return paginas
}
