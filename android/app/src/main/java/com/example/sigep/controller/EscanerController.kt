package com.example.sigep.controller

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.sigep.model.DatosDocumento
import com.example.sigep.model.LectorDocumento
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface ResultadoEscaneo {
    data class Exito(val datos: DatosDocumento) : ResultadoEscaneo
    data object SinDatos : ResultadoEscaneo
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
            val texto = suspendCancellableCoroutine { continuacion ->
                reconocedor.process(imagen)
                    .addOnSuccessListener { continuacion.resume(it.text) }
                    .addOnFailureListener { continuacion.resumeWithException(it) }
            }
            val datos = LectorDocumento.analizar(texto)
            if (datos.vacio) ResultadoEscaneo.SinDatos else ResultadoEscaneo.Exito(datos)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo leer el documento", e)
            ResultadoEscaneo.Falla("No se pudo leer la imagen. Inténtalo de nuevo o escribe los datos a mano.")
        }
    }
}
