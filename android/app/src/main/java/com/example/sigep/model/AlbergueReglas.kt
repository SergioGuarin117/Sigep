package com.example.sigep.model

// Reglas puras (sin Android) para crear un albergue desde la app. Repiten lo que valida el servidor
// (backend/src/middlewares/validarAlbergues.js) para avisar antes de enviar.

const val MAXIMO_NOMBRE_ALBERGUE = 120
const val MAXIMO_DIRECCION_ALBERGUE = 255

/** Solo el coordinador municipal crea albergues (el servidor tambien lo exige). */
fun puedeCrearAlbergue(rol: Rol): Boolean = rol == Rol.COORDINADOR_MUNICIPAL

/** Resultado de validar el formulario: o el cuerpo listo para enviar, o el mensaje para la persona. */
sealed interface ResultadoAlbergueNuevo {
    data class Valido(val cuerpo: AlbergueNuevo) : ResultadoAlbergueNuevo
    data class Invalido(val mensaje: String) : ResultadoAlbergueNuevo
}

/** Acepta "4.65", "4,65" y "-74.08"; rechaza texto, notacion cientifica, NaN e infinitos. */
fun leerCoordenada(texto: String): Double? {
    val limpio = texto.trim().replace(',', '.')
    if (!Regex("-?\\d{1,3}(\\.\\d{1,10})?").matches(limpio)) return null
    return limpio.toDoubleOrNull()
}

/**
 * Valida los campos del formulario "Nuevo albergue". La capacidad es obligatoria; la ubicacion es opcional,
 * pero latitud y longitud van juntas (el servidor exige el par).
 */
fun validarAlbergueNuevo(
    nombre: String,
    direccion: String,
    capacidad: String,
    latitud: String,
    longitud: String
): ResultadoAlbergueNuevo {
    val nombreLimpio = nombre.trim()
    val direccionLimpia = direccion.trim()
    if (nombreLimpio.isEmpty()) return ResultadoAlbergueNuevo.Invalido("Escribe el nombre del albergue.")
    if (nombreLimpio.length > MAXIMO_NOMBRE_ALBERGUE) {
        return ResultadoAlbergueNuevo.Invalido("El nombre no puede pasar de $MAXIMO_NOMBRE_ALBERGUE caracteres.")
    }
    if (direccionLimpia.length > MAXIMO_DIRECCION_ALBERGUE) {
        return ResultadoAlbergueNuevo.Invalido("La dirección no puede pasar de $MAXIMO_DIRECCION_ALBERGUE caracteres.")
    }
    val personas = leerEntero(capacidad)
        ?: return ResultadoAlbergueNuevo.Invalido("La capacidad debe ser un número entero (0 o más).")

    val hayLatitud = latitud.isNotBlank()
    val hayLongitud = longitud.isNotBlank()
    if (hayLatitud != hayLongitud) {
        return ResultadoAlbergueNuevo.Invalido("Escribe la latitud y la longitud juntas, o deja ambas vacías.")
    }
    var lat: Double? = null
    var lon: Double? = null
    if (hayLatitud) {
        lat = leerCoordenada(latitud)
        lon = leerCoordenada(longitud)
        if (lat == null || lat < -90.0 || lat > 90.0) {
            return ResultadoAlbergueNuevo.Invalido("La latitud debe estar entre -90 y 90 (por ejemplo, 4.65).")
        }
        if (lon == null || lon < -180.0 || lon > 180.0) {
            return ResultadoAlbergueNuevo.Invalido("La longitud debe estar entre -180 y 180 (por ejemplo, -74.08).")
        }
    }
    return ResultadoAlbergueNuevo.Valido(
        AlbergueNuevo(
            nombre = nombreLimpio,
            direccion = direccionLimpia.ifEmpty { null },
            capacidad_personas = personas,
            latitud = lat,
            longitud = lon
        )
    )
}
