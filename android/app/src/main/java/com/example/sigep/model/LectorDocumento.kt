package com.example.sigep.model

import java.text.Normalizer

/** Datos que se pudieron leer de un documento. Lo que no se encontró queda en null. */
data class DatosDocumento(
    val nombres: String? = null,
    val apellidos: String? = null,
    val documento: String? = null,
    val tipoDocumento: String? = null,
    val tipoSangre: String? = null
) {
    val vacio: Boolean get() = nombres == null && apellidos == null && documento == null && tipoSangre == null
}

/**
 * Interpreta el texto que el OCR lee de un documento de identidad (cédula, tarjeta de identidad, carné)
 * y propone los campos del registro. Es lógica pura, sin Android, para poder probarla en el computador.
 * Siempre es una propuesta: el personal revisa y corrige los campos antes de registrar.
 */
object LectorDocumento {

    private val ETIQUETAS_APELLIDO = setOf("APELLIDOS", "APELLIDO")
    private val ETIQUETAS_NOMBRE = setOf("NOMBRES", "NOMBRE")

    // Primeras palabras de líneas que son encabezados o etiquetas, nunca el valor de un nombre.
    private val NO_ES_NOMBRE = setOf(
        "APELLIDOS", "APELLIDO", "NOMBRES", "NOMBRE", "NUMERO", "NUIP", "FECHA", "LUGAR", "ESTATURA",
        "SEXO", "GS", "RH", "DOCUMENTO", "CEDULA", "TARJETA", "REPUBLICA", "IDENTIFICACION", "PERSONAL",
        "NACIMIENTO", "EXPEDICION", "FIRMA", "INDICE", "COLOMBIA", "REGISTRADOR", "NACIONAL", "ESTADO", "CIVIL",
        "PASAPORTE", "PASSPORT", "NACIONALIDAD", "DONANTE", "ORGANOS", "SANGRE", "TIPO"
    )

    private val REGEX_NUMERO = Regex("""(?<!\d)(\d{1,3}(?:[. ]\d{3}){1,3}|\d{6,11})(?!\d)""")
    private val REGEX_SANGRE = Regex("""(?<![A-Z0-9])(AB|A|B|O)\s*(?:RH\s*)?(\+|-|POSITIVO|NEGATIVO|POS|NEG)(?![A-Z])""")
    private val REGEX_NOMBRE_VALIDO = Regex("""^[\p{L}][\p{L}' .-]{1,59}$""")

    fun analizar(texto: String): DatosDocumento {
        val lineas = texto.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lineas.isEmpty()) return DatosDocumento()
        val claves = lineas.map { clave(it) }
        val numero = buscarDocumento(lineas, claves)
        return DatosDocumento(
            nombres = buscarValor(lineas, claves, ETIQUETAS_NOMBRE),
            apellidos = buscarValor(lineas, claves, ETIQUETAS_APELLIDO),
            documento = numero,
            tipoDocumento = buscarTipoDocumento(claves.joinToString(" ")),
            tipoSangre = buscarSangre(claves)
        )
    }

    /** Mayúsculas, sin tildes ni signos: sirve para comparar etiquetas sin importar cómo las leyó el OCR. */
    private fun clave(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .uppercase()
            .replace(Regex("[^A-Z0-9+\\- ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun primeraPalabra(clave: String) = clave.substringBefore(' ')

    private fun esValorDeNombre(original: String, clave: String): Boolean =
        clave.isNotEmpty() && primeraPalabra(clave) !in NO_ES_NOMBRE &&
            original.none { it.isDigit() } && REGEX_NOMBRE_VALIDO.matches(original)

    private fun buscarValor(lineas: List<String>, claves: List<String>, etiquetas: Set<String>): String? {
        for (i in lineas.indices) {
            if (primeraPalabra(claves[i]) !in etiquetas) continue
            // Caso 1: "NOMBRES: JUAN CARLOS" en la misma línea.
            val resto = lineas[i].replaceFirst(Regex("""^\s*\p{L}+\s*[:\-.]?\s*"""), "").trim()
            if (resto.isNotEmpty() && esValorDeNombre(resto, clave(resto))) return aTitulo(resto)
            // Caso 2: la etiqueta está sola y el valor va en la línea siguiente.
            val siguiente = lineas.getOrNull(i + 1) ?: continue
            if (esValorDeNombre(siguiente, claves[i + 1])) return aTitulo(siguiente)
        }
        return null
    }

    private fun aTitulo(s: String): String =
        s.trim().replace(Regex("\\s+"), " ").split(' ').joinToString(" ") { palabra ->
            palabra.lowercase().replaceFirstChar { it.uppercase() }
        }

    private fun buscarDocumento(lineas: List<String>, claves: List<String>): String? {
        data class Candidato(val digitos: String, val prioridad: Int)
        val candidatos = mutableListOf<Candidato>()
        for (i in lineas.indices) {
            val conEtiqueta = primeraPalabra(claves[i]).let { it == "NUMERO" || it == "NUIP" || it == "NO" } ||
                claves[i].startsWith("CC ") || claves[i].startsWith("C C ")
            val etiquetaSola = claves[i] == "NUMERO" || claves[i] == "NUIP"
            val textos = if (etiquetaSola) listOfNotNull(lineas.getOrNull(i + 1)) else listOf(lineas[i])
            for (t in textos) {
                for (m in REGEX_NUMERO.findAll(t)) {
                    val digitos = m.value.filter { it.isDigit() }
                    if (digitos.length !in 6..11) continue
                    val conPuntos = m.value.contains('.')
                    val prioridad = (if (conEtiqueta || etiquetaSola) 2 else 0) + (if (conPuntos) 1 else 0)
                    candidatos += Candidato(digitos, prioridad)
                }
            }
        }
        return candidatos.maxWithOrNull(compareBy<Candidato> { it.prioridad }.thenBy { it.digitos.length })?.digitos
    }

    private fun buscarTipoDocumento(todo: String): String? = when {
        "CEDULA DE CIUDADANIA" in todo -> "CC"
        "TARJETA DE IDENTIDAD" in todo -> "TI"
        "CEDULA DE EXTRANJERIA" in todo -> "CE"
        "PASAPORTE" in todo || "PASSPORT" in todo -> "PA"
        else -> null
    }

    /** Solo se toma el grupo sanguíneo de líneas que lo anuncian (G.S., RH, sangre), para no confundir letras sueltas. */
    private fun buscarSangre(claves: List<String>): String? {
        for (i in claves.indices) {
            val c = claves[i]
            val anuncia = c.contains("SANGRE") || c.startsWith("GS") || c.startsWith("G S") || c.contains(" RH") || c.startsWith("RH")
            if (!anuncia) continue
            val zona = if (REGEX_SANGRE.containsMatchIn(c)) c else claves.getOrNull(i + 1) ?: continue
            val m = REGEX_SANGRE.find(zona) ?: continue
            val signo = if (m.groupValues[2].startsWith("+") || m.groupValues[2].startsWith("POS")) "+" else "-"
            return m.groupValues[1] + signo
        }
        return null
    }
}
