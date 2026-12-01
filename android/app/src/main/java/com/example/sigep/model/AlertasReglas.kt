package com.example.sigep.model

// Reglas puras (sin Android) de la pantalla de alertas: permisos y textos. Replican las del backend
// (backend/src/middlewares/validarAlertas.js) para ocultar lo que el servidor rechazaria.

/** Valores de síndrome que acepta la API, en el orden en que se ofrecen al crear una alerta. */
val SINDROMES_ALERTA = listOf("febril", "gastrointestinal", "respiratorio", "trauma", "otro")

fun etiquetaSindromeAlerta(valor: String?): String = when (valor) {
    "febril" -> "Febril"
    "gastrointestinal" -> "Gastrointestinal"
    "respiratorio" -> "Respiratorio"
    "trauma" -> "Trauma"
    "otro" -> "Otro"
    else -> "Sin clasificar"
}

private fun ligadoAAlbergue(rol: Rol) = rol == Rol.ADMIN_ALBERGUE || rol == Rol.BRIGADISTA

/** ¿Este rol puede crear alertas manuales? (no el director de IPS). */
fun puedeCrearAlertas(rol: Rol): Boolean =
    rol == Rol.COORDINADOR_MUNICIPAL || rol == Rol.MEDICO_TRIAGE || ligadoAAlbergue(rol)

/**
 * ¿Puede crear una alerta en [albergueId]? Coordinador y médico, en cualquiera (o sin albergue);
 * administrador de albergue y brigadista, solo en el suyo.
 */
fun puedeCrearAlertaEn(rol: Rol, albergueIdPropio: Long?, albergueId: Long?): Boolean = when {
    rol == Rol.COORDINADOR_MUNICIPAL || rol == Rol.MEDICO_TRIAGE -> true
    ligadoAAlbergue(rol) -> albergueIdPropio != null && albergueId == albergueIdPropio
    else -> false
}

/**
 * ¿Puede cambiar el estado de una alerta? Coordinador y médico, cualquiera; administrador de albergue,
 * solo las de su albergue. Reabrir una alerta resuelta: solo el coordinador.
 */
fun puedeCambiarEstadoAlerta(
    rol: Rol,
    albergueIdPropio: Long?,
    albergueIdAlerta: Long?,
    estaResuelta: Boolean,
    nuevoEstadoResuelta: Boolean
): Boolean {
    val gestor = rol == Rol.COORDINADOR_MUNICIPAL || rol == Rol.MEDICO_TRIAGE ||
        (rol == Rol.ADMIN_ALBERGUE && albergueIdPropio != null && albergueIdPropio == albergueIdAlerta)
    if (!gestor) return false
    if (estaResuelta && !nuevoEstadoResuelta && rol != Rol.COORDINADOR_MUNICIPAL) return false
    return true
}

/** Solo el coordinador lanza la búsqueda de brotes a demanda. */
fun puedeBuscarBrotes(rol: Rol): Boolean = rol == Rol.COORDINADOR_MUNICIPAL

/** Texto para el usuario tras una pasada de detección. */
fun resumenDeteccion(creadas: Int, actualizadas: Int, brotes: Int): String = when {
    brotes == 0 -> "No se detectaron brotes con los datos actuales."
    creadas == 0 && actualizadas == 0 -> "Se detectaron $brotes brote(s), pero ya estaban resueltos o sin cambios."
    else -> buildString {
        if (creadas > 0) append("$creadas alerta(s) nueva(s)")
        if (creadas > 0 && actualizadas > 0) append(" y ")
        if (actualizadas > 0) append("$actualizadas actualizada(s)")
        append(".")
    }
}

/** Riesgo estimado por la IA (0 a 1) como porcentaje entero (truncado: 0,999 se muestra 99 %). */
fun porcentajeRiesgo(riesgo: Double?): Int? = riesgo?.let { (it * 100).toInt().coerceIn(0, 100) }
