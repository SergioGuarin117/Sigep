package com.example.sigep

import com.example.sigep.controller.*
import com.example.sigep.view.*
import com.example.sigep.model.Rol
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.ComponentActivity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast.makeText
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.offset



class MainActivity : ComponentActivity() {
    // Android 17 bloquea por defecto la red local (el emulador llega al PC por 10.0.2.2).
    private val pedirRedLocal =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Abre el almacen de sesion y recupera la sesion guardada antes de dibujar la app.
        SesionController.iniciar(applicationContext)

        if (Build.VERSION.SDK_INT >= 37 &&
            checkSelfPermission(PERMISO_RED_LOCAL) != PackageManager.PERMISSION_GRANTED
        ) {
            pedirRedLocal.launch(PERMISO_RED_LOCAL)
        }

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = AzulSigep,
                    onPrimary = Color.White,
                    secondary = AzulSigep,
                    tertiary = AzulSigep
                )
            ) {
                AplicacionSIGEP()
            }
        }
    }
}

private const val PERMISO_RED_LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
fun AplicacionSIGEP() {
    var mostrarRegistro by rememberSaveable { mutableStateOf(false) }
    val sesion by SesionController.sesion.collectAsState()
    val sesionExpirada by SesionController.sesionExpirada.collectAsState()
    val contexto = LocalContext.current

    // Con una sesion guardada, se confirma con el servidor el rol y el nombre vigentes.
    LaunchedEffect(sesion?.id) {
        if (sesion != null) {
            SesionController.refrescarPerfil()
        }
    }

    // Si el servidor rechazo el token, se avisa una vez y se vuelve al inicio de sesion.
    LaunchedEffect(sesionExpirada) {
        if (sesionExpirada) {
            Toast.makeText(
                contexto,
                "Tu sesión expiró. Inicia sesión de nuevo.",
                Toast.LENGTH_LONG
            ).show()
            SesionController.avisoExpiradaMostrado()
        }
    }

    when {
        sesion != null -> PantallaPrincipal(
            nombreUsuario = sesion?.nombre.orEmpty(),
            rol = sesion?.rol ?: Rol.BRIGADISTA,
            miId = sesion?.id ?: 0L,
            albergueId = sesion?.albergueId,
            ipsId = sesion?.ipsId,
            onCerrarSesion = {
                mostrarRegistro = false
                SesionController.cerrarSesion()
            }
        )

        mostrarRegistro -> PantallaRegistro(
            onVolver = { mostrarRegistro = false },
            onRegistroExitoso = { _ -> mostrarRegistro = false }
        )

        else -> PantallaLogin(
            onCrearCuenta = { mostrarRegistro = true },
            onLoginExitoso = { _ -> }
        )
    }
}
