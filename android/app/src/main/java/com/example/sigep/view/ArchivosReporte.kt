package com.example.sigep.view

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

private const val CARPETA = "reportes"
private const val VIDA_MS = 24L * 60 * 60 * 1000

/** Guarda el archivo en la cache de la app (temporal) y borra los reportes de más de un día. */
fun guardarReporte(contexto: Context, nombre: String, bytes: ByteArray): File {
    val carpeta = File(contexto.cacheDir, CARPETA).apply { mkdirs() }
    val limite = System.currentTimeMillis() - VIDA_MS
    carpeta.listFiles()?.filter { it.isFile && it.lastModified() < limite }?.forEach { it.delete() }
    // `nombre` ya viene limpio (nombreArchivoReporte); aun asi solo se usa el ultimo tramo.
    val archivo = File(carpeta, File(nombre).name)
    archivo.writeBytes(bytes)
    return archivo
}

/** Abre el selector de apps (Drive, WhatsApp, correo, Archivos…) con el archivo adjunto. */
fun compartirArchivo(contexto: Context, archivo: File, mime: String, asunto: String) {
    val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.archivos", archivo)
    val intento = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, asunto)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    contexto.startActivity(Intent.createChooser(intento, "Compartir reporte"))
}
