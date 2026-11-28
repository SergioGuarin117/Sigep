package com.example.sigep.view

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.sigep.controller.EscanerController
import com.example.sigep.controller.ResultadoEscaneo
import com.example.sigep.model.DatosDocumento
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Espera al proveedor de cámara de CameraX sin bloquear la pantalla. */
private suspend fun obtenerProveedor(contexto: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { continuacion ->
        val futuro = ProcessCameraProvider.getInstance(contexto)
        futuro.addListener({
            try {
                continuacion.resume(futuro.get())
            } catch (e: Exception) {
                continuacion.resumeWithException(e)
            }
        }, ContextCompat.getMainExecutor(contexto))
    }

private fun Context.actividad(): ComponentActivity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Escáner de documentos: vista de la cámara (CameraX), botón para fotografiar y alternativa de elegir una foto
 * de la galería. El texto se lee en el teléfono; la imagen no se guarda.
 */
@Composable
fun PantallaEscaner(onDatos: (DatosDocumento, String) -> Unit, onCerrar: () -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()

    var permiso by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(contexto, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var permisoRechazado by remember { mutableStateOf(false) }
    var procesando by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }

    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        permiso = concedido
        permisoRechazado = !concedido
    }
    LaunchedEffect(Unit) {
        if (!permiso) pedirPermiso.launch(Manifest.permission.CAMERA)
    }

    val captura = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    val vista = remember { PreviewView(contexto).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    // Enlaza la cámara mientras la pantalla está visible y la libera al salir.
    LaunchedEffect(permiso) {
        if (!permiso) return@LaunchedEffect
        val duenio = contexto.actividad()
        if (duenio == null) {
            mensaje = "No se pudo abrir la cámara. Elige una foto de la galería."
            return@LaunchedEffect
        }
        var proveedor: ProcessCameraProvider? = null
        try {
            proveedor = obtenerProveedor(contexto)
            val previa = Preview.Builder().build().also { it.surfaceProvider = vista.surfaceProvider }
            proveedor.unbindAll()
            proveedor.bindToLifecycle(duenio, CameraSelector.DEFAULT_BACK_CAMERA, previa, captura)
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mensaje = "Este dispositivo no tiene cámara disponible. Elige una foto de la galería."
        } finally {
            proveedor?.unbindAll()
        }
    }

    fun procesar(leer: suspend () -> ResultadoEscaneo) {
        alcance.launch {
            procesando = true
            mensaje = null
            when (val r = leer()) {
                is ResultadoEscaneo.Exito -> onDatos(r.datos, r.texto)
                is ResultadoEscaneo.SinDatos ->
                    mensaje = "No se pudo leer el documento. Acércalo, mejora la luz y evita reflejos; o elige otra foto." +
                        if (r.texto.isBlank()) "" else "\n\nTexto leído: " + r.texto.replace('\n', ' ').take(160)
                is ResultadoEscaneo.Falla -> mensaje = r.mensaje
            }
            procesando = false
        }
    }

    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) procesar { EscanerController.leerUri(contexto, uri) }
    }
    fun abrirGaleria() = galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    fun tomarFoto() {
        captura.takePicture(
            ContextCompat.getMainExecutor(contexto),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imagen: ImageProxy) {
                    val bitmap = try { imagen.toBitmap() } catch (e: Exception) { null }
                    val rotacion = imagen.imageInfo.rotationDegrees
                    imagen.close()
                    if (bitmap == null) {
                        mensaje = "No se pudo procesar la foto. Inténtalo de nuevo."
                    } else {
                        procesar { EscanerController.leerBitmap(bitmap, rotacion) }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    mensaje = "No se pudo tomar la foto. Inténtalo de nuevo."
                }
            }
        )
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (permiso) {
            AndroidView(factory = { vista }, modifier = Modifier.fillMaxSize())
            // Marco guía con proporción de cédula.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.9f)
                    .aspectRatio(1.58f)
                    .border(BorderStroke(2.dp, Color.White), RoundedCornerShape(12.dp))
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (permisoRechazado) "Sin permiso de cámara no se puede escanear. Puedes elegir una foto de la galería o escribir los datos."
                    else "Se necesita permiso para usar la cámara.",
                    color = Color.White,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                BotonPrimario("Dar permiso de cámara", onClick = { pedirPermiso.launch(Manifest.permission.CAMERA) })
            }
        }

        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x99000000)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Escanear documento", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                "Encuadra la cédula o el carné dentro del marco, con buena luz y sin reflejos. " +
                    "La imagen se lee en el teléfono y no se guarda.",
                color = Color.White,
                fontSize = 12.sp
            )
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            mensaje?.let { Text(it, color = Color(0xFFFFD08A), fontSize = 13.sp, textAlign = TextAlign.Center) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { if (!procesando) abrirGaleria() }) {
                    Text("Galería", color = Color.White, fontWeight = FontWeight.Medium)
                }
                Box(
                    Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(if (permiso && !procesando) Color.White else Color(0x66FFFFFF))
                        .clickable(enabled = permiso && !procesando) { tomarFoto() }
                )
                TextButton(onClick = { if (!procesando) onCerrar() }) {
                    Text("Cancelar", color = Color.White, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (procesando) {
            Box(Modifier.fillMaxSize().background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = Color.White)
                    Text("Leyendo documento…", color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}
