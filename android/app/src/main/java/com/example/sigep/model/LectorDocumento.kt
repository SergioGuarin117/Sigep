package com.example.sigep.model

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max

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
 * Una línea de texto leída por el OCR y su posición en la imagen (en píxeles).
 * Si no se conoce la posición, todos los valores de la caja son 0 y solo cuenta el orden de las líneas.
 */
data class LineaOcr(
    val texto: String,
    val izquierda: Int = 0,
    val arriba: Int = 0,
    val derecha: Int = 0,
    val abajo: Int = 0
) {
    val alto: Int get() = abajo - arriba
    val ancho: Int get() = derecha - izquierda
    val tieneCaja: Boolean get() = alto > 0 && ancho > 0
}

/**
 * Interpreta el texto que el OCR lee de un documento de identidad (cédula, tarjeta de identidad, carné)
 * y propone los campos del registro. Es lógica pura, sin Android, para poder probarla en el computador.
 *
 * El OCR suele entregar las líneas en un orden distinto al visual (etiquetas primero, valores después, o por
 * columnas), así que cuando hay posiciones se busca el valor que está justo debajo (o a la derecha) de cada
 * etiqueta, en vez de fiarse del orden del texto. Siempre es una propuesta: el personal revisa los campos.
 */
object LectorDocumento {

    private val ETIQUETAS_APELLIDO = setOf("APELLIDOS", "APELLIDO")
    private val ETIQUETAS_NOMBRE = setOf("NOMBRES", "NOMBRE")

    // Palabras de encabezados y etiquetas de los documentos: una línea que las contenga no es un nombre.
    private val NO_ES_NOMBRE = setOf(
        "APELLIDOS", "APELLIDO", "NOMBRES", "NOMBRE", "NUMERO", "NUIP", "FECHA", "LUGAR", "ESTATURA",
        "SEXO", "GS", "RH", "DOCUMENTO", "CEDULA", "TARJETA", "REPUBLICA", "IDENTIFICACION", "PERSONAL",
        "NACIMIENTO", "EXPEDICION", "FIRMA", "INDICE", "COLOMBIA", "REGISTRADOR", "REGISTRADURIA", "NACIONAL",
        "ESTADO", "CIVIL", "PASAPORTE", "PASSPORT", "NACIONALIDAD", "DONANTE", "ORGANOS", "SANGRE", "TIPO",
        "CIUDADANIA", "IDENTIDAD", "EXTRANJERIA", "DERECHO", "VALIDO", "VALIDEZ"
    )

    private val REGEX_NUMERO = Regex("""(?<!\d)(\d{1,3}(?:[. ]\d{3}){1,3}|\d{6,11})(?!\d)""")
    private val REGEX_NUMERO_CON_PUNTOS = Regex("""^\d{1,3}(\.\d{3}){2,3}$""")
    private val REGEX_SANGRE = Regex("""(?<![A-Z0-9])(AB|A|B|O)\s*(?:RH\s*)?(\+|-|POSITIVO|NEGATIVO|POS|NEG)(?![A-Z])""")
    private val REGEX_NOMBRE_VALIDO = Regex("""^[\p{L}][\p{L}' .-]{1,59}$""")

    /** Para pruebas y para texto sin posiciones: cada línea cuenta solo por su orden. */
    fun analizar(texto: String): DatosDocumento = analizar(
        texto.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { LineaOcr(it) }
    )

    fun analizar(entrada: List<LineaOcr>): DatosDocumento {
        val lineas = entrada.map { it.copy(texto = it.texto.trim()) }.filter { it.texto.isNotEmpty() }
        if (lineas.isEmpty()) return DatosDocumento()
        val claves = lineas.map { clave(it.texto) }
        val nombresYApellidos = buscarNombresYApellidos(lineas, claves)
        return DatosDocumento(
            nombres = nombresYApellidos.second,
            apellidos = nombresYApellidos.first,
            documento = buscarDocumento(lineas, claves),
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

    /** Distancia de edición entre dos palabras (tolera una letra mal leída: "APELLIDQS"). */
    private fun distancia(a: String, b: String): Int {
        var anterior = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val actual = IntArray(b.length + 1)
            actual[0] = i
            for (j in 1..b.length) {
                val costo = if (a[i - 1] == b[j - 1]) 0 else 1
                actual[j] = minOf(actual[j - 1] + 1, anterior[j] + 1, anterior[j - 1] + costo)
            }
            anterior = actual
        }
        return anterior[b.length]
    }

    private fun esEtiqueta(clave: String, etiquetas: Set<String>): Boolean {
        val palabra = primeraPalabra(clave)
        if (palabra in etiquetas) return true
        return palabra.length >= 6 && etiquetas.any { distancia(palabra, it) <= 1 }
    }

    private fun esValorDeNombre(original: String, clave: String): Boolean =
        clave.isNotEmpty() &&
            clave.split(' ').none { it in NO_ES_NOMBRE } &&
            original.none { it.isDigit() } && REGEX_NOMBRE_VALIDO.matches(original)

    // ------------------------------------------------------------ nombres y apellidos

    private enum class Disposicion { VALOR_DEBAJO, VALOR_ARRIBA }

    private class Hallazgo(val indice: Int, val puntaje: Double)

    /**
     * Devuelve (apellidos, nombres). En unas cédulas la etiqueta va ENCIMA del valor (modelo digital) y en otras
     * DEBAJO (modelo anterior: "GUARIN OLAYA" y luego "APELLIDOS"). Se prueban las dos disposiciones y se queda
     * la que encuentra más campos y, a igualdad, la de valores más cercanos a sus etiquetas.
     */
    private fun buscarNombresYApellidos(lineas: List<LineaOcr>, claves: List<String>): Pair<String?, String?> {
        val etiquetaApellido = lineas.indices.firstOrNull { esEtiqueta(claves[it], ETIQUETAS_APELLIDO) }
        val etiquetaNombre = lineas.indices.firstOrNull { esEtiqueta(claves[it], ETIQUETAS_NOMBRE) }

        // Caso 1: "NOMBRES: JUAN CARLOS" en la misma línea que la etiqueta.
        fun enLaMismaLinea(i: Int?): String? {
            if (i == null) return null
            val resto = lineas[i].texto.replaceFirst(Regex("""^\s*\p{L}+\s*[:\-.]?\s*"""), "").trim()
            return if (resto.isNotEmpty() && esValorDeNombre(resto, clave(resto))) aTitulo(resto) else null
        }
        val apellidoEnLinea = enLaMismaLinea(etiquetaApellido)
        val nombreEnLinea = enLaMismaLinea(etiquetaNombre)

        val conPosiciones = (etiquetaApellido?.let { lineas[it].tieneCaja } ?: false) ||
            (etiquetaNombre?.let { lineas[it].tieneCaja } ?: false)

        if (!conPosiciones) {
            // Sin posiciones solo se conoce el orden del texto: el valor es la línea siguiente a la etiqueta.
            fun siguiente(i: Int?, enLinea: String?): String? {
                if (enLinea != null || i == null) return enLinea
                val k = i + 1
                return if (k < lineas.size && esValorDeNombre(lineas[k].texto, claves[k])) aTitulo(lineas[k].texto) else null
            }
            return Pair(siguiente(etiquetaApellido, apellidoEnLinea), siguiente(etiquetaNombre, nombreEnLinea))
        }

        var mejor: Pair<String?, String?> = Pair(apellidoEnLinea, nombreEnLinea)
        var mejorCantidad = -1
        var mejorPuntaje = Double.MAX_VALUE
        for (disposicion in Disposicion.entries) {
            val usadas = mutableSetOf<Int>()
            var puntajeTotal = 0.0
            fun resolver(i: Int?, enLinea: String?): String? {
                if (enLinea != null || i == null) return enLinea
                val h = vecinaPorPosicion(lineas, claves, i, disposicion, usadas) ?: return null
                usadas += h.indice
                puntajeTotal += h.puntaje
                return aTitulo(unirContinuacion(lineas, claves, h.indice, disposicion, usadas))
            }
            val apellidos = resolver(etiquetaApellido, apellidoEnLinea)
            val nombres = resolver(etiquetaNombre, nombreEnLinea)
            val cantidad = listOfNotNull(apellidos, nombres).size
            if (cantidad > mejorCantidad || (cantidad == mejorCantidad && puntajeTotal < mejorPuntaje)) {
                mejor = Pair(apellidos, nombres)
                mejorCantidad = cantidad
                mejorPuntaje = puntajeTotal
            }
        }
        return mejor
    }

    /**
     * La línea válida más cercana a la etiqueta: debajo de ella (o en la misma fila, a su derecha) si el valor va
     * debajo; o justo encima si la etiqueta va debajo del valor.
     */
    private fun vecinaPorPosicion(
        lineas: List<LineaOcr>, claves: List<String>, i: Int, disposicion: Disposicion, excluidas: Set<Int>
    ): Hallazgo? {
        val e = lineas[i]
        if (!e.tieneCaja) return null
        var mejor: Hallazgo? = null
        for (j in lineas.indices) {
            if (j == i || j in excluidas || !lineas[j].tieneCaja) continue
            val c = lineas[j]
            if (!esValorDeNombre(c.texto, claves[j])) continue
            val puntaje: Double
            if (disposicion == Disposicion.VALOR_ARRIBA) {
                val dy = (e.arriba - c.abajo).toDouble()                       // espacio entre el valor y la etiqueta
                if (dy < -0.6 * c.alto || dy > 3.0 * max(e.alto, c.alto)) continue
                val solapa = c.izquierda <= e.derecha && c.derecha >= e.izquierda
                val alineada = abs(c.izquierda - e.izquierda) <= e.ancho
                if (!solapa && !alineada) continue
                puntaje = dy.coerceAtLeast(0.0) + 0.3 * abs(c.izquierda - e.izquierda)
            } else {
                val dy = (c.arriba - e.abajo).toDouble()
                val mismaFila = abs(c.arriba - e.arriba) <= 0.6 * e.alto
                if (!mismaFila && dy < -0.6 * e.alto) continue
                if (dy > 3.0 * max(e.alto, c.alto)) continue
                val dx: Double
                if (mismaFila) {
                    if (c.izquierda < e.derecha - 0.2 * e.ancho) continue      // debe quedar a la derecha
                    dx = (c.izquierda - e.derecha).toDouble()
                    if (dx > 4.0 * e.ancho) continue
                } else {
                    val solapa = c.izquierda <= e.derecha && c.derecha >= e.izquierda
                    val alineada = abs(c.izquierda - e.izquierda) <= e.ancho
                    if (!solapa && !alineada) continue
                    dx = abs(c.izquierda - e.izquierda).toDouble()
                }
                puntaje = (if (mismaFila) 0.0 else dy.coerceAtLeast(0.0)) + 0.3 * dx
            }
            if (mejor == null || puntaje < mejor.puntaje) mejor = Hallazgo(j, puntaje)
        }
        return mejor
    }

    /** Apellidos o nombres largos se parten en dos renglones: une el vecino pegado y del mismo tamaño. */
    private fun unirContinuacion(
        lineas: List<LineaOcr>, claves: List<String>, j: Int, disposicion: Disposicion, excluidas: Set<Int>
    ): String {
        val base = lineas[j]
        if (!base.tieneCaja) return base.texto
        for (k in lineas.indices) {
            if (k == j || k in excluidas) continue
            val d = lineas[k]
            if (!d.tieneCaja || !esValorDeNombre(d.texto, claves[k])) continue
            val mismoTamano = abs(d.alto - base.alto) <= 0.4 * base.alto
            val alineada = abs(d.izquierda - base.izquierda) <= 0.5 * base.ancho
            if (!mismoTamano || !alineada) continue
            val holgura = (0.4 * base.alto).toInt()
            if (disposicion == Disposicion.VALOR_ARRIBA) {
                // El renglón anterior queda justo encima del que está pegado a la etiqueta.
                if (base.arriba - d.abajo in (-(0.2 * base.alto).toInt())..holgura && d.arriba < base.arriba) {
                    return d.texto + " " + base.texto
                }
            } else if (d.arriba - base.abajo in (-(0.2 * base.alto).toInt())..holgura && d.arriba > base.arriba) {
                return base.texto + " " + d.texto
            }
        }
        return base.texto
    }

    private fun aTitulo(s: String): String =
        s.trim().replace(Regex("\\s+"), " ").split(' ').joinToString(" ") { palabra ->
            palabra.lowercase().replaceFirstChar { it.uppercase() }
        }

    // ------------------------------------------------------------ número de documento

    private fun buscarDocumento(lineas: List<LineaOcr>, claves: List<String>): String? {
        data class Candidato(val digitos: String, val prioridad: Int)
        val candidatos = mutableListOf<Candidato>()
        for (i in lineas.indices) {
            val conEtiqueta = primeraPalabra(claves[i]).let { it == "NUMERO" || it == "NUIP" || it == "NO" } ||
                claves[i].startsWith("CC ") || claves[i].startsWith("C C ")
            val etiquetaSola = claves[i] == "NUMERO" || claves[i] == "NUIP"
            val textos = when {
                !etiquetaSola -> listOf(lineas[i].texto)
                lineas[i].tieneCaja -> listOfNotNull(numeroCercano(lineas, i)?.texto)
                else -> listOfNotNull(lineas.getOrNull(i + 1)?.texto)
            }
            for (t in textos) {
                for (m in REGEX_NUMERO.findAll(t)) {
                    val digitos = m.value.filter { it.isDigit() }
                    if (digitos.length !in 6..11) continue
                    val formatoCedula = REGEX_NUMERO_CON_PUNTOS.matches(m.value.trim())
                    val prioridad = (if (conEtiqueta || etiquetaSola) 2 else 0) +
                        (if (m.value.contains('.')) 1 else 0) + (if (formatoCedula) 2 else 0)
                    candidatos += Candidato(digitos, prioridad)
                }
            }
        }
        return candidatos.maxWithOrNull(compareBy<Candidato> { it.prioridad }.thenBy { it.digitos.length })?.digitos
    }

    /** Línea con un número que queda debajo o a la derecha de la etiqueta NÚMERO/NUIP. */
    private fun numeroCercano(lineas: List<LineaOcr>, i: Int): LineaOcr? {
        val e = lineas[i]
        return lineas.indices
            .filter { it != i && lineas[it].tieneCaja && REGEX_NUMERO.containsMatchIn(lineas[it].texto) }
            .map { lineas[it] }
            .filter { it.arriba >= e.arriba - 0.6 * e.alto && it.arriba - e.abajo <= 3.0 * max(e.alto, it.alto) }
            .minByOrNull { abs(it.arriba - e.arriba) + 0.3 * abs(it.izquierda - e.izquierda) }
    }

    private fun buscarTipoDocumento(todo: String): String? = when {
        "CEDULA DE CIUDADANIA" in todo -> "CC"
        "TARJETA DE IDENTIDAD" in todo -> "TI"
        "CEDULA DE EXTRANJERIA" in todo -> "CE"
        "PASAPORTE" in todo || "PASSPORT" in todo -> "PA"
        else -> null
    }

    // ------------------------------------------------------------ grupo sanguíneo

    /** El OCR suele leer la letra O como cero ("0+"): solo se corrige junto a un signo + o -. */
    private fun corregirCero(c: String) = c.replace(Regex("""(?<![A-Z0-9])0(?=\s*[+\-])"""), "O")

    /** Solo se toma el grupo sanguíneo de líneas que lo anuncian (G.S., RH, sangre), para no confundir letras sueltas. */
    private fun buscarSangre(claves: List<String>): String? {
        for (i in claves.indices) {
            val c = corregirCero(claves[i])
            val anuncia = c.contains("SANGRE") || c.startsWith("GS") || c.startsWith("G S") || c.contains(" RH") || c.startsWith("RH")
            if (!anuncia) continue
            val zona = if (REGEX_SANGRE.containsMatchIn(c)) c else claves.getOrNull(i + 1)?.let { corregirCero(it) } ?: continue
            val m = REGEX_SANGRE.find(zona) ?: continue
            val signo = if (m.groupValues[2].startsWith("+") || m.groupValues[2].startsWith("POS")) "+" else "-"
            return m.groupValues[1] + signo
        }
        return null
    }
}
