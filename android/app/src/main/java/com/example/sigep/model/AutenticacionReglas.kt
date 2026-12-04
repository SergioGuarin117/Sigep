package com.example.sigep.model

/**
 * Reglas puras de autenticacion (sin Android ni red) para poder probarlas con JUnit.
 * Deben coincidir con la validacion del backend (validarAuth.js) y su limite de intentos (seguridad.js).
 */
object AutenticacionReglas {
    const val MIN_CONTRASENA = 6
    /** bcrypt solo usa los primeros 72 bytes; el backend rechaza mas que eso. */
    const val MAX_BYTES_CONTRASENA = 72
    const val ESPERA_POR_DEFECTO_SEG = 60
    private const val ESPERA_MAXIMA_SEG = 24 * 3600

    /** Mensaje para mostrar si la contrasena no sirve para crear la cuenta; null si es valida. */
    fun errorContrasena(contrasena: String): String? = when {
        contrasena.length < MIN_CONTRASENA -> "La contraseña debe tener al menos $MIN_CONTRASENA caracteres"
        contrasena.toByteArray(Charsets.UTF_8).size > MAX_BYTES_CONTRASENA ->
            "La contraseña es demasiado larga (máximo $MAX_BYTES_CONTRASENA bytes)"
        else -> null
    }

    /** Segundos de espera segun la cabecera Retry-After (solo la forma en segundos). */
    fun segundosDeEspera(retryAfter: String?): Int {
        val segundos = retryAfter?.trim()?.toIntOrNull()
        return if (segundos == null || segundos < 1) ESPERA_POR_DEFECTO_SEG else minOf(segundos, ESPERA_MAXIMA_SEG)
    }

    /** "45 segundos", "1 minuto", "5 minutos", "2 horas": redondea hacia arriba para no prometer de menos. */
    fun textoEspera(segundos: Int): String {
        val s = segundos.coerceAtLeast(1)
        return when {
            s < 60 -> unidad(s, "segundo")
            s < 3600 -> unidad((s + 59) / 60, "minuto")
            else -> unidad((s + 3599) / 3600, "hora")
        }
    }

    private fun unidad(n: Int, nombre: String) = if (n == 1) "1 $nombre" else "$n ${nombre}s"

    fun mensajeBloqueo(segundos: Int): String =
        "Demasiados intentos. Espera ${textoEspera(segundos)} e inténtalo de nuevo."
}
