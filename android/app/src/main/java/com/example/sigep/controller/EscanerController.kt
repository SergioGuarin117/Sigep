package com.example.sigep.controller

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.sigep.model.DatosDocumento
import com.example.sigep.model.LectorDocumento
import com.example.sigep.model.LineaOcr
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface ResultadoEscaneo {
    /** texto: lo que el OCR leyó, para que el personal pueda verlo y corregir a mano. */
    data class Exito(val datos: DatosDocumento, val texto: String) : ResultadoEscaneo
    data class SinDatos(val texto: String) : ResultadoEscaneo
    data class Falla(val mensaje: String) : ResultadoEscaneo
}

/**
 * Controlador del escáner de documentos. El texto se lee en el teléfono con ML Kit (modelo incluido en la app,
 * funciona sin internet) y la imagen no se guarda ni se envía a ningún servidor: solo viajan al servidor
 * los campos que el personal confirme al registrar al paciente.
 */
object EscanerController {
    private const val LADO_MAXIMO = 2200

    private val reconocedor by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun leerBitmap(bitmap: Bitmap, rotacionGrados: Int): ResultadoEscaneo {
        val reducido = withContext(Dispatchers.Default) { reducir(bitmap) }
        return leer { InputImage.fromBitmap(reducido, rotacionGrados) }
    }

    suspend fun leerUri(contexto: Context, uri: Uri): ResultadoEscaneo =
        leer { InputImage.fromFilePath(contexto, uri) }

    /** Reduce fotos muy grandes: el OCR no mejora con más píxeles y sí gasta memoria. */
    private fun reducir(bitmap: Bitmap): Bitmap {
        val mayor = maxOf(bitmap.width, bitmap.height)
        if (mayor <= LADO_MAXIMO) return bitmap
        val escala = LADO_MAXIMO.toFloat() / mayor
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * escala).toInt(), (bitmap.height * escala).toInt(), true)
    }

    private suspend fun leer(crearImagen: () -> InputImage): ResultadoEscaneo {
        return try {
            val imagen = withContext(Dispatchers.IO) { crearImagen() }
            val leido = suspendCancellableCoroutine<Text> { continuacion ->
                reconocedor.process(imagen)
                    .addOnSuccessListener { continuacion.resume(it) }
                    .addOnFailureListener { continuacion.resumeWithException(it) }
            }
            // Se conserva la posición de cada línea: el OCR no siempre las entrega en el orden visual.
            val lineas = leido.textBlocks.flatMap { it.lines }.map { l ->
                val caja = l.boundingBox
                if (caja != null) LineaOcr(l.text, caja.left, caja.top, caja.right, caja.bottom) else LineaOcr(l.text)
            }
            val texto = lineas.joinToString("\n") { it.texto }
            val datos = LectorDocumento.analizar(lineas)
            if (datos.vacio) ResultadoEscaneo.SinDatos(texto) else ResultadoEscaneo.Exito(datos, texto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo leer el documento", e)
            ResultadoEscaneo.Falla("No se pudo leer la imagen. Inténtalo de nuevo o escribe los datos a mano.")
        }
    }
}
