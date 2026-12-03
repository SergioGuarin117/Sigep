package com.example.sigep.model

import java.util.Locale

// Reglas puras (sin Android) de la matriz de recursos: permisos, textos y proyeccion del mapa.

/** Estado de una celda de la matriz. `valor` es el texto que entrega la API. */
enum class EstadoRecurso(val valor: String, val etiqueta: String, val gravedad: Int) {
    DEFICIT("deficit", "Déficit", 3),
    AJUSTADO("ajustado", "Ajustado", 2),
    SUFICIENTE("suficiente", "Suficiente", 1),
    SIN_DATOS("sin_datos", "Sin datos", 0);

    companion object {
        fun desdeValor(valor: String?): EstadoRecurso =
            entries.firstOrNull { it.valor == valor } ?: SIN_DATOS
    }
}

/** Estados de una recomendacion. */
enum class EstadoRecomendacion(val valor: String, val etiqueta: String) {
    SUGERIDA("sugerida", "Sugerida"),
    APROBADA("aprobada", "Aprobada"),
    RECHAZADA("rechazada", "Rechazada"),
    EJECUTADA("ejecutada", "Ejecutada");

    companion object {
        fun desdeValor(valor: String?): EstadoRecomendacion =
            entries.firstOrNull { it.valor == valor } ?: SUGERIDA
    }
}

/** Ven la matriz y las recomendaciones (igual que el servidor). */
fun puedeVerMatriz(rol: Rol): Boolean =
    rol == Rol.COORDINADOR_MUNICIPAL || rol == Rol.MEDICO_TRIAGE || rol == Rol.DIRECTOR_IPS

/** Solo el coordinador genera recomendaciones y las aprueba, rechaza o marca como ejecutadas. */
fun puedeDecidirRecomendaciones(rol: Rol): Boolean = rol == Rol.COORDINADOR_MUNICIPAL

/** Decisiones que admite una recomendacion segun su estado actual (mismas transiciones que la API). */
fun decisionesPosibles(estado: EstadoRecomendacion): List<EstadoRecomendacion> = when (estado) {
    EstadoRecomendacion.SUGERIDA -> listOf(EstadoRecomendacion.APROBADA, EstadoRecomendacion.RECHAZADA)
    EstadoRecomendacion.APROBADA -> listOf(EstadoRecomendacion.EJECUTADA, EstadoRecomendacion.RECHAZADA)
    EstadoRecomendacion.RECHAZADA, EstadoRecomendacion.EJECUTADA -> emptyList()
}

/** Texto del boton de cada decision. */
fun accionDecision(estado: EstadoRecomendacion): String = when (estado) {
    EstadoRecomendacion.APROBADA -> "Aprobar"
    EstadoRecomendacion.RECHAZADA -> "Rechazar"
    EstadoRecomendacion.EJECUTADA -> "Marcar ejecutada"
    EstadoRecomendacion.SUGERIDA -> "Sugerir"
}

/** Frase de una recomendacion: que se mueve, cuanto, desde donde y hacia donde. */
fun textoRecomendacion(tipo: String?, descripcion: String?, cantidad: Int?, origen: String?, destino: String?): String {
    val recurso = descripcion?.takeIf { it.isNotBlank() } ?: "recurso"
    val cuanto = cantidad ?: 0
    val desde = origen?.takeIf { it.isNotBlank() } ?: "el origen"
    val hacia = destino?.takeIf { it.isNotBlank() } ?: "el destino"
    return if (tipo == "cama") {
        "Reservar $cuanto × $recurso en $desde para pacientes de $hacia"
    } else {
        "Enviar $cuanto × $recurso de $desde a $hacia"
    }
}

fun etiquetaTipoRecurso(tipo: String?): String = when (tipo) {
    "cama" -> "Camas"
    "medicamento" -> "Medicamento"
    "insumo" -> "Insumo"
    "personal" -> "Personal"
    else -> "Recurso"
}

/** "850 m" por debajo de 1 km y "2,5 km" desde ahi; vacio si no se conoce. */
fun textoDistancia(metros: Int?): String? = when {
    metros == null || metros < 0 -> null
    metros < 1000 -> "$metros m"
    else -> String.format(Locale.forLanguageTag("es-CO"), "%.1f km", metros / 1000.0)
}

/** Mensaje tras generar recomendaciones. */
fun resumenGeneracion(generadas: Int, sinCubrir: Int): String = when {
    generadas == 0 && sinCubrir == 0 -> "No hay faltantes: la red cubre la demanda actual."
    generadas == 0 -> "No hay excedentes para cubrir $sinCubrir faltante(s)."
    sinCubrir == 0 -> "$generadas recomendación(es) generada(s)."
    else -> "$generadas recomendación(es) generada(s); $sinCubrir faltante(s) sin cubrir."
}

/** Texto de un faltante que ningun excedente alcanza a cubrir. */
fun textoSinCubrir(recurso: String?, centro: String?, faltante: Int?): String =
    "${recurso ?: "Recurso"} · ${centro ?: "centro"}: faltan ${faltante ?: 0}"

/** Ordena las recomendaciones: primero las que esperan decision, luego aprobadas y, al final, las cerradas. */
fun ordenRecomendacion(estado: EstadoRecomendacion): Int = when (estado) {
    EstadoRecomendacion.SUGERIDA -> 0
    EstadoRecomendacion.APROBADA -> 1
    EstadoRecomendacion.EJECUTADA -> 2
    EstadoRecomendacion.RECHAZADA -> 3
}

// ---------------------------------------------------------------- mapa

/** Punto del mapa ya proyectado a pixeles (origen arriba a la izquierda). */
data class PuntoMapa(val x: Float, val y: Float)

/**
 * Proyecta coordenadas (latitud, longitud) a un rectangulo de [ancho] x [alto] con [margen] alrededor.
 * Mantiene la proporcion (la longitud se acorta con el coseno de la latitud media) y centra el conjunto;
 * el norte queda arriba. Con un solo punto, o todos iguales, devuelve el centro.
 */
fun proyectarPuntos(puntos: List<Pair<Double, Double>>, ancho: Float, alto: Float, margen: Float): List<PuntoMapa> {
    if (puntos.isEmpty()) return emptyList()
    val util = (ancho - 2 * margen).coerceAtLeast(1f)
    val utilAlto = (alto - 2 * margen).coerceAtLeast(1f)
    val latMin = puntos.minOf { it.first }
    val latMax = puntos.maxOf { it.first }
    val lonMin = puntos.minOf { it.second }
    val lonMax = puntos.maxOf { it.second }
    val factor = Math.cos(Math.toRadians((latMin + latMax) / 2))
    val dx = (lonMax - lonMin) * factor
    val dy = latMax - latMin
    if (dx <= 1e-9 && dy <= 1e-9) return puntos.map { PuntoMapa(ancho / 2, alto / 2) }
    val escala = minOf(
        if (dx > 1e-9) util / dx else Double.MAX_VALUE,
        if (dy > 1e-9) utilAlto / dy else Double.MAX_VALUE
    )
    val ocupadoX = dx * escala
    val ocupadoY = dy * escala
    val inicioX = margen + (util - ocupadoX) / 2
    val inicioY = margen + (utilAlto - ocupadoY) / 2
    return puntos.map { (lat, lon) ->
        PuntoMapa(
            x = (inicioX + (lon - lonMin) * factor * escala).toFloat(),
            y = (inicioY + (latMax - lat) * escala).toFloat()
        )
    }
}
