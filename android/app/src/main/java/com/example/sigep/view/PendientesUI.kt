package com.example.sigep.view

import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sigep.model.EstadoPendiente
import com.example.sigep.model.Pendiente
import com.example.sigep.model.RepositorioSigep
import com.example.sigep.model.TipoPendiente
import com.example.sigep.model.enCola
import com.example.sigep.model.idLocal
import com.example.sigep.model.textoPendientes
import com.example.sigep.model.textoRechazados

private val FondoAviso = Color(0xFFFDF0DE)
private val ColorAviso = Color(0xFFB8741A)

/** Franja bajo el encabezado: cuanto hay guardado sin enviar. Se toca para revisarlo. No aparece si la cola esta vacia. */
@Composable
fun BarraPendientes(repo: RepositorioSigep, enviando: Boolean, onEnviar: () -> Unit, onVer: () -> Unit) {
    val cola = repo.pendientes.toList()
    if (cola.isEmpty()) return
    val partes = listOf(textoPendientes(cola), textoRechazados(cola)).filter { it.isNotBlank() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(FondoAviso)
            .clickable(onClick = onVer)
            .padding(start = 16.dp, top = 2.dp, bottom = 2.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            partes.joinToString(" · "),
            color = ColorAviso,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (enCola(cola).isNotEmpty()) {
            TextButton(onClick = onEnviar, enabled = !enviando) {
                Text(if (enviando) "Enviando…" else "Enviar ahora", color = ColorAviso, fontSize = 12.sp)
            }
        } else {
            TextButton(onClick = onVer) { Text("Revisar", color = ColorAviso, fontSize = 12.sp) }
        }
    }
}

private fun titulo(repo: RepositorioSigep, p: Pendiente): String {
    val r = p.registro
    return when (p.tipo) {
        TipoPendiente.REGISTRO -> "Registro · ${r?.nombres.orEmpty()} ${r?.apellidos.orEmpty()}".trim()
        TipoPendiente.EVALUACION -> {
            val id = p.pacienteId ?: p.pacienteClave?.let { idLocal(it) }
            "Evaluación · ${id?.let { repo.pacientePorId(it)?.nombreCompleto } ?: "paciente"}"
        }
    }
}

/** Lista de lo que esta sin enviar o fue rechazado, con la opcion de descartarlo. */
@Composable
fun DialogoPendientes(repo: RepositorioSigep, enviando: Boolean, onEnviar: () -> Unit, onCerrar: () -> Unit) {
    var porDescartar by remember { mutableStateOf<Pendiente?>(null) }
    val cola = repo.pendientes.toList().sortedBy { it.creadoEn }

    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Color.White,
        title = { Text("Envíos pendientes") },
        text = {
            if (cola.isEmpty()) {
                Text("No hay nada pendiente.", color = TextoSuave, fontSize = 13.sp)
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Se guardaron en este teléfono y se envían solos al volver la señal, en el orden en que se hicieron.",
                        color = TextoSuave,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    cola.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider(color = BordeSuave)
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(titulo(repo, p), color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("Guardado a las ${formatoHora(p.creadoEn)}", color = TextoSuave, fontSize = 11.sp)
                                if (p.estado == EstadoPendiente.RECHAZADO) {
                                    Text("Rechazado: ${p.motivo.orEmpty()}", color = RojoSigep, fontSize = 12.sp)
                                } else {
                                    Text("Esperando conexión", color = ColorAviso, fontSize = 12.sp)
                                }
                            }
                            TextButton(onClick = { porDescartar = p }) { Text("Descartar", color = RojoSigep, fontSize = 12.sp) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (enCola(cola).isNotEmpty()) {
                TextButton(onClick = onEnviar, enabled = !enviando) {
                    Text(if (enviando) "Enviando…" else "Enviar ahora", color = AzulSigep, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = { TextButton(onClick = onCerrar) { Text("Cerrar") } }
    )

    porDescartar?.let { p ->
        AlertDialog(
            onDismissRequest = { porDescartar = null },
            containerColor = Color.White,
            title = { Text("¿Descartar este envío?") },
            text = {
                Text(
                    titulo(repo, p) + ".\nNo llegará al servidor y no se podrá recuperar." +
                        if (p.tipo == TipoPendiente.REGISTRO) "\nTambién se descartan sus evaluaciones pendientes." else "",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { repo.descartarPendiente(p.clave); porDescartar = null }) {
                    Text("Descartar", color = RojoSigep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { porDescartar = null }) { Text("Conservar") } }
        )
    }
}

/** Antes de cerrar sesion con envios sin enviar: enviarlos, borrarlos o quedarse. */
@Composable
fun DialogoSalirConPendientes(
    repo: RepositorioSigep,
    enviando: Boolean,
    onEnviar: () -> Unit,
    onSalirYBorrar: () -> Unit,
    onCancelar: () -> Unit
) {
    val cola = repo.pendientes.toList()
    // Si todo se envio mientras el dialogo estaba abierto, se puede salir sin perder nada.
    LaunchedEffect(cola.isEmpty()) { if (cola.isEmpty()) onSalirYBorrar() }
    if (cola.isEmpty()) return
    AlertDialog(
        onDismissRequest = onCancelar,
        containerColor = Color.White,
        title = { Text("Hay datos sin enviar") },
        text = {
            Text(
                (listOf(textoPendientes(cola), textoRechazados(cola)).filter { it.isNotBlank() }.joinToString(" · ")) +
                    ".\nSi cierras sesión ahora se borrarán de este teléfono.",
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onEnviar, enabled = !enviando) {
                Text(if (enviando) "Enviando…" else "Enviar ahora", color = AzulSigep, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onSalirYBorrar) { Text("Salir y borrar", color = RojoSigep) }
                TextButton(onClick = onCancelar) { Text("Cancelar") }
            }
        }
    )
}

/** Llama a `onDisponible` cada vez que el telefono recupera una conexion (y al empezar, si ya la tiene). */
@Composable
fun AlRecuperarRed(onDisponible: () -> Unit) {
    val contexto = LocalContext.current
    val ultimo = rememberUpdatedState(onDisponible)
    DisposableEffect(contexto) {
        val gestor = contexto.getSystemService(ConnectivityManager::class.java)
        val llamada = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { ultimo.value() }
        }
        try {
            gestor?.registerDefaultNetworkCallback(llamada)
        } catch (e: Exception) {
            // Sin permiso o sin servicio de red: queda el reintento periodico.
        }
        onDispose {
            try { gestor?.unregisterNetworkCallback(llamada) } catch (e: Exception) { /* ya estaba suelto */ }
        }
    }
}
