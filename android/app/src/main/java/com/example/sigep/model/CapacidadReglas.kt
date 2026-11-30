package com.example.sigep.model

// Reglas puras (sin Android) de la pantalla de red asistencial: permisos y validacion de formularios.

/** Semaforo de capacidad de una IPS. `valor` es el texto que entrega la API (null = sin datos). */
enum class NivelSemaforo(val valor: String?, val etiqueta: String) {
    VERDE("verde", "Verde · Con capacidad"),
    AMARILLO("amarillo", "Amarillo · Precaución"),
    ROJO("rojo", "Rojo · Saturada"),
    SIN_DATOS(null, "Sin datos");

    companion object {
        fun desdeValor(valor: String?): NivelSemaforo =
            entries.firstOrNull { it.valor != null && it.valor == valor } ?: SIN_DATOS
    }
}

/** Riesgo sanitario de un albergue. */
enum class NivelRiesgo(val valor: String, val etiqueta: String) {
    ALTO("alto", "Riesgo alto"),
    MEDIO("medio", "Riesgo medio"),
    BAJO("bajo", "Riesgo bajo"),
    SIN_DATOS("sin_datos", "Sin datos");

    companion object {
        fun desdeValor(valor: String?): NivelRiesgo =
            entries.firstOrNull { it.valor == valor } ?: SIN_DATOS
    }
}

/** Valores que acepta la API para cada factor de riesgo, en orden de gravedad. */
val NIVELES_FACTOR = listOf("bajo", "medio", "alto")

fun etiquetaNivelFactor(valor: String?): String =
    valor?.replaceFirstChar { it.uppercase() } ?: "Sin dato"

/** El coordinador edita cualquier IPS; el director de IPS solo la suya. */
fun puedeEditarIps(rol: Rol, ipsPropia: Long?, ipsId: Long): Boolean =
    rol == Rol.COORDINADOR_MUNICIPAL || (rol == Rol.DIRECTOR_IPS && ipsPropia != null && ipsPropia == ipsId)

/** El coordinador registra en cualquier albergue; administrador y brigadista, solo en el suyo. */
fun puedeRegistrarRiesgo(rol: Rol, albergueProp: Long?, albergueId: Long): Boolean =
    rol == Rol.COORDINADOR_MUNICIPAL ||
        ((rol == Rol.ADMIN_ALBERGUE || rol == Rol.BRIGADISTA) && albergueProp != null && albergueProp == albergueId)

fun etiquetaTipoCama(tipo: String): String = when (tipo) {
    "general" -> "Camas generales"
    "uci" -> "Camas UCI"
    "urgencias" -> "Urgencias"
    else -> tipo
}

val TIPOS_CAMA = listOf("general", "uci", "urgencias")
val CATEGORIAS_INVENTARIO = listOf("medicamento", "insumo")

fun etiquetaCategoria(categoria: String): String = when (categoria) {
    "medicamento" -> "Medicamento"
    "insumo" -> "Insumo"
    else -> categoria
}

private const val MAXIMO_ENTERO = 1_000_000

/** Lee un entero >= 0 del texto de un campo; null si esta vacio o no es valido. */
fun leerEntero(texto: String): Int? {
    val limpio = texto.trim()
    if (limpio.isEmpty() || limpio.length > 8 || !limpio.all { it.isDigit() }) return null
    return limpio.toInt().takeIf { it <= MAXIMO_ENTERO }
}

/** Error de un par "parte de total" (ocupadas de total, disponibles de total) o null si es valido. */
fun errorParteDeTotal(textoTotal: String, textoParte: String, nombreParte: String): String? {
    val total = leerEntero(textoTotal) ?: return "El total debe ser un número entero (0 o más)."
    val parte = leerEntero(textoParte) ?: return "$nombreParte debe ser un número entero (0 o más)."
    if (parte > total) return "$nombreParte no puede superar el total."
    return null
}

fun porcentaje(parte: Int, total: Int): Int? =
    if (total > 0) Math.round(parte * 100f / total) else null
