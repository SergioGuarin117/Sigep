package com.example.sigep.view

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.sigep.model.DiaCasosDto
import com.example.sigep.model.LineaInforme
import com.example.sigep.model.TipoLinea
import com.example.sigep.model.alturaBarra
import com.example.sigep.model.alturaDe
import com.example.sigep.model.alturaLinea
import com.example.sigep.model.fechaCorta
import com.example.sigep.model.inicialDia
import com.example.sigep.model.paginar
import java.io.ByteArrayOutputStream

// Genera el PDF con la API nativa de Android (PdfDocument): sin dependencias nuevas, funciona sin internet.

private const val ANCHO = 595          // A4 a 72 ppp
private const val ALTO = 842
private const val MARGEN = 48f
private const val ALTO_GRAFICO = 150f
private val AZUL = Color.parseColor("#304A78")
private val GRIS = Color.parseColor("#6B7280")
private val BARRA = Color.parseColor("#C3CFE8")

private fun pintura(tam: Float, color: Int = Color.parseColor("#1F2937"), negrita: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = tam
    this.color = color
    typeface = if (negrita) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
}

/** Reduce la letra (hasta 8 pt) si el texto no cabe en el ancho util de la pagina. */
private fun ajustar(p: Paint, texto: String): Paint {
    val util = ANCHO - 2 * MARGEN
    while (p.measureText(texto) > util && p.textSize > 8f) p.textSize -= 0.5f
    return p
}

/**
 * Crea el PDF del informe. `lineas` ya viene sin la lista por dia: si hay `dias` se dibuja un grafico de barras
 * al final (en la misma pagina si cabe, o en una nueva).
 */
fun generarPdfInforme(lineas: List<LineaInforme>, dias: List<DiaCasosDto>): ByteArray {
    val alturaUtil = ALTO - 2 * MARGEN - 20f
    val paginas = paginar(lineas, alturaUtil).ifEmpty { listOf(emptyList()) }
    val hayGrafico = dias.isNotEmpty()
    // Se decide antes si el grafico cabe en la ultima pagina para escribir bien "pagina n de N".
    val grafico = ALTO_GRAFICO + 60f
    val graficoAparte = hayGrafico && alturaDe(paginas.last()) + grafico > alturaUtil
    val total = paginas.size + if (graficoAparte) 1 else 0

    val documento = PdfDocument()
    var numero = 0

    fun abrir(): PdfDocument.Page {
        numero += 1
        return documento.startPage(PdfDocument.PageInfo.Builder(ANCHO, ALTO, numero).create())
    }

    fun cerrar(pagina: PdfDocument.Page) {
        pagina.canvas.drawText("SIGEP · página $numero de $total", MARGEN, ALTO - 28f, pintura(9f, GRIS))
        documento.finishPage(pagina)
    }

    paginas.forEachIndexed { indice, contenido ->
        val pagina = abrir()
        val c = pagina.canvas
        var y = MARGEN
        contenido.forEach { linea ->
            val alto = alturaLinea(linea.tipo)
            val base = y + alto - 6f
            when (linea.tipo) {
                TipoLinea.TITULO -> c.drawText(linea.texto, MARGEN, base, ajustar(pintura(20f, AZUL, true), linea.texto))
                TipoLinea.SUBTITULO -> c.drawText(linea.texto, MARGEN, base, ajustar(pintura(13f, GRIS), linea.texto))
                TipoLinea.SECCION -> {
                    c.drawText(linea.texto, MARGEN, base, ajustar(pintura(11f, AZUL, true), linea.texto))
                    c.drawLine(MARGEN, base + 4f, ANCHO - MARGEN, base + 4f, Paint().apply { color = BARRA; strokeWidth = 1f })
                }
                TipoLinea.DATO -> "•  ${linea.texto}".let { c.drawText(it, MARGEN + 6f, base, ajustar(pintura(11f), it)) }
                TipoLinea.NOTA -> c.drawText(linea.texto, MARGEN, base, ajustar(pintura(10f, GRIS), linea.texto))
            }
            y += alto
        }
        if (indice == paginas.lastIndex && hayGrafico && !graficoAparte) dibujarGrafico(c, dias, y + 24f)
        cerrar(pagina)
    }

    if (graficoAparte) {
        val pagina = abrir()
        dibujarGrafico(pagina.canvas, dias, MARGEN + 20f)
        cerrar(pagina)
    }

    val salida = ByteArrayOutputStream()
    documento.writeTo(salida)
    documento.close()
    return salida.toByteArray()
}

private fun dibujarGrafico(c: android.graphics.Canvas, dias: List<DiaCasosDto>, yInicio: Float) {
    c.drawText("CASOS NUEVOS POR DÍA", MARGEN, yInicio, pintura(11f, AZUL, true))
    val maximo = (dias.maxOfOrNull { it.casos ?: 0 } ?: 0).coerceAtLeast(1)
    val util = ANCHO - 2 * MARGEN
    val hueco = 6f
    val ancho = (util - hueco * (dias.size - 1)) / dias.size
    val base = yInicio + 24f + ALTO_GRAFICO
    val altoMax = ALTO_GRAFICO - 24f
    val relleno = Paint().apply { color = BARRA }
    val ultimo = Paint().apply { color = AZUL }
    val numeros = dias.size <= 15
    dias.forEachIndexed { i, d ->
        val n = d.casos ?: 0
        val alto = alturaBarra(n, maximo, minimo = 3f, rango = altoMax - 3f)
        val x = MARGEN + i * (ancho + hueco)
        c.drawRect(x, base - alto, x + ancho, base, if (i == dias.lastIndex) ultimo else relleno)
        if (numeros) {
            val p = pintura(9f).apply { textAlign = Paint.Align.CENTER }
            c.drawText(n.toString(), x + ancho / 2, base - alto - 3f, p)
            c.drawText(inicialDia(d.dia), x + ancho / 2, base + 12f, pintura(9f, GRIS).apply { textAlign = Paint.Align.CENTER })
        }
    }
    val pie = pintura(9f, GRIS)
    c.drawText(fechaCorta(dias.first().dia), MARGEN, base + 28f, pie)
    c.drawText(fechaCorta(dias.last().dia), ANCHO - MARGEN - pie.measureText(fechaCorta(dias.last().dia)), base + 28f, pie)
}
