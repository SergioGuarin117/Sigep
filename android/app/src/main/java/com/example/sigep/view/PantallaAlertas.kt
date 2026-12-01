package com.example.sigep.view

import com.example.sigep.controller.AlertasController
import com.example.sigep.controller.ResultadoDeteccion
import com.example.sigep.controller.ResultadoGuardar
import com.example.sigep.controller.ResultadoSync
import com.example.sigep.model.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private const val MAXIMO_TITULO = 200

/**
 * Alertas epidemiologicas de la API: las detecta la IA (exceso de casos por albergue y sindrome) o las crea el
 * personal. Quien puede crear y cambiar estados lo define CapacidadReglas/AlertasReglas (igual que el servidor).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContenidoAlertas(
    repo: RepositorioSigep,
    rol: Rol,
    albergueId: Long?,
    onMensaje: (String) -> Unit
) {
    var pestana by rememberSaveable { mutableIntStateOf(0) }
    var expandida by remember { mutableStateOf<Long?>(null) }
    var creando by remember { mutableStateOf(false) }
    var cargando by remember { mutableStateOf(true) }
    var ocupado by remember { mutableStateOf(false) }
    var aviso by remember { mutableStateOf<String?>(null) }
    val alcance = rememberCoroutineScope()

    fun actualizar() {
        alcance.launch {
            cargando = true
            aviso = when (AlertasController.sincronizar(repo)) {
                ResultadoSync.EXITO -> null
                ResultadoSync.SIN_CONEXION -> "Sin conexión con el servidor: se muestran los últimos datos guardados."
                ResultadoSync.SIN_PERMISO -> "Tu rol no tiene permiso para ver las alertas."
                ResultadoSync.ERROR -> "No se pudieron cargar las alertas. Intenta de nuevo."
            }
            cargando = false
        }
    }
    LaunchedEffect(Unit) { actualizar() }

    fun cambiarEstado(alerta: Alerta, estado: EstadoAlerta) {
        if (ocupado) return
        alcance.launch {
            ocupado = true
            onMensaje(
                when (val r = AlertasController.cambiarEstado(repo, alerta, estado)) {
                    ResultadoGuardar.Exito -> "Estado actualizado: ${estado.etiqueta.lowercase()}."
                    is ResultadoGuardar.Rechazado -> r.mensaje
                    ResultadoGuardar.SinConexion -> "Sin conexión: no se guardó el cambio."
                }
            )
            ocupado = false
        }
    }

    fun buscarBrotes() {
        if (ocupado) return
        alcance.launch {
            ocupado = true
            onMensaje(
                when (val r = AlertasController.detectar(repo)) {
                    is ResultadoDeteccion.Exito -> resumenDeteccion(r.creadas, r.actualizadas, r.brotes)
                    ResultadoDeteccion.IaNoDisponible -> "El servicio de IA no está disponible. Intenta más tarde."
                    ResultadoDeteccion.EnCurso -> "Ya hay una búsqueda en curso. Intenta en unos segundos."
                    ResultadoDeteccion.SinPermiso -> "Solo el coordinador puede buscar brotes."
                    ResultadoDeteccion.SinConexion -> "Sin conexión con el servidor."
                    is ResultadoDeteccion.Falla -> r.mensaje
                }
            )
            ocupado = false
        }
    }

    val orden = compareBy<Alerta> { it.nivel.orden }.thenByDescending { it.creadaEn }
    val activas = repo.alertas.filter { it.estado != EstadoAlerta.RESUELTA }.sortedWith(orden)
    val resueltas = repo.alertas.filter { it.estado == EstadoAlerta.RESUELTA }.sortedByDescending { it.creadaEn }
    val lista = if (pestana == 0) activas else resueltas
    val puedeCrear = puedeCrearAlertas(rol) && (rol == Rol.COORDINADOR_MUNICIPAL || rol == Rol.MEDICO_TRIAGE || albergueId != null)

    Column(Modifier.fillMaxSize()) {
        BarraContexto()
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row {
                Text(
                    "Riesgos detectados y seguimiento de la respuesta",
                    color = TextoSuave, fontSize = 12.sp, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { actualizar() }, enabled = !cargando) {
                    Text(if (cargando) "Actualizando…" else "Actualizar", color = AzulSigep, fontSize = 12.sp)
                }
            }
            aviso?.let { BannerInfo(it) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TarjetaResumen(
                    activas.count { it.nivel == NivelAlerta.CRITICA }.toString(), "Crítica",
                    Modifier.weight(1f)
                )
                TarjetaResumen(
                    activas.count { it.nivel == NivelAlerta.ALTA }.toString(), "Altas",
                    Modifier.weight(1f)
                )
                TarjetaResumen(
                    activas.count { it.nivel == NivelAlerta.MODERADA }.toString(), "Moderadas",
                    Modifier.weight(1f)
                )
            }

            Segmento(
                opciones = listOf("Activas · ${activas.size}", "Resueltas · ${resueltas.size}"),
                seleccion = pestana,
                onSeleccion = { pestana = it; expandida = null }
            )

            if (lista.isEmpty() && !cargando) {
                Text(
                    if (pestana == 0) "No hay alertas activas." else "Aún no hay alertas resueltas.",
                    color = TextoSuave,
                    fontSize = 13.sp
                )
            }

            lista.forEach { alerta ->
                val abierta = expandida == alerta.id
                Tarjeta(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { expandida = if (abierta) null else alerta.id }
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .width(4.dp)
                                    .background(alerta.nivel.color, RoundedCornerShape(4.dp))
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        alerta.nivel.etiqueta,
                                        color = alerta.nivel.color,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (alerta.deIa) Pastilla("Detectada por IA", AzulSigep)
                                }
                                Text(
                                    alerta.titulo,
                                    color = TextoOscuro,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${alerta.ubicacion} · ${hace(alerta.creadaEn)}",
                                    color = TextoSuave,
                                    fontSize = 12.sp
                                )
                                Text(
                                    alerta.estado.etiqueta,
                                    color = AzulSigep,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        if (abierta) {
                            DetalleAlerta(alerta)
                            val puedeReabrir = puedeCambiarEstadoAlerta(rol, albergueId, alerta.albergueId, alerta.estado == EstadoAlerta.RESUELTA, false)
                            if (alerta.estado != EstadoAlerta.RESUELTA && puedeReabrir) {
                                Text("Cambiar estado", color = TextoSuave, fontSize = 11.sp)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        EstadoAlerta.EVALUACION,
                                        EstadoAlerta.SEGUIMIENTO,
                                        EstadoAlerta.INTERVENCION
                                    ).forEach { estado ->
                                        ChipSeleccion(
                                            texto = estado.etiqueta,
                                            seleccionado = alerta.estado == estado,
                                            onClick = { if (alerta.estado != estado) cambiarEstado(alerta, estado) }
                                        )
                                    }
                                }
                                TextButton(enabled = !ocupado, onClick = {
                                    cambiarEstado(alerta, EstadoAlerta.RESUELTA)
                                    expandida = null
                                }) { Text("Marcar como resuelta", color = VerdeSigep) }
                            } else if (alerta.estado == EstadoAlerta.RESUELTA && puedeReabrir) {
                                TextButton(enabled = !ocupado, onClick = {
                                    cambiarEstado(alerta, EstadoAlerta.EVALUACION)
                                    expandida = null
                                }) { Text("Reabrir alerta", color = AzulSigep) }
                            } else {
                                Text(
                                    if (alerta.estado == EstadoAlerta.RESUELTA) {
                                        "Solo el coordinador puede reabrir una alerta resuelta."
                                    } else {
                                        "Solo lectura: el estado lo cambian el coordinador, el médico o el administrador de ese albergue."
                                    },
                                    color = TextoSuave, fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            if (puedeCrear) BotonPrimario("Nueva alerta", onClick = { creando = true })
            if (puedeBuscarBrotes(rol)) {
                BotonTextoCentrado(
                    if (ocupado) "Buscando…" else "Buscar brotes ahora",
                    onClick = { buscarBrotes() },
                    color = AzulSigep
                )
            }
        }
    }

    if (creando) {
        DialogoNuevaAlerta(
            rol = rol,
            albergueIdPropio = albergueId,
            onCancelar = { creando = false },
            onCrear = { nivel, sindrome, titulo, albergue, descripcion ->
                creando = false
                alcance.launch {
                    ocupado = true
                    onMensaje(
                        when (val r = AlertasController.crear(repo, nivel, sindrome, titulo, albergue, descripcion)) {
                            ResultadoGuardar.Exito -> "Alerta creada."
                            is ResultadoGuardar.Rechazado -> r.mensaje
                            ResultadoGuardar.SinConexion -> "Sin conexión: no se creó la alerta."
                        }
                    )
                    pestana = 0
                    ocupado = false
                }
            }
        )
    }
}

/** Parte expandida de una alerta: de que trata, por que se genero y como ha evolucionado. */
@Composable
private fun DetalleAlerta(alerta: Alerta) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FilaDato("Síndrome", etiquetaSindromeAlerta(alerta.sindrome))
        if (alerta.casos > 0) FilaDato("Casos en la ventana", alerta.casos.toString())
        porcentajeRiesgo(alerta.riesgoIa)?.let { FilaDato("Riesgo estimado por la IA", "$it %") }
        FilaDato("Origen", if (alerta.deIa) "Detectada automáticamente" else "Registrada por el personal")
        alerta.descripcion?.let { Text(it, color = TextoOscuro, fontSize = 12.sp) }
        if (alerta.motivos.isNotEmpty()) {
            Text("Por qué se generó", color = TextoSuave, fontSize = 11.sp)
            alerta.motivos.forEach { Text("• $it", color = TextoOscuro, fontSize = 12.sp) }
        }
        if (alerta.historial.isNotEmpty()) {
            Text("Seguimiento", color = TextoSuave, fontSize = 11.sp)
            alerta.historial.take(3).forEach { h ->
                val cuando = h.enMillis?.let { " · ${hace(it)}" }.orEmpty()
                val nota = h.nota?.let { " — $it" }.orEmpty()
                Text("• ${h.estado.etiqueta}$cuando$nota", color = TextoOscuro, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogoNuevaAlerta(
    rol: Rol,
    albergueIdPropio: Long?,
    onCancelar: () -> Unit,
    onCrear: (NivelAlerta, String, String, Long?, String?) -> Unit
) {
    // Administrador y brigadista solo pueden crear alertas en su albergue; coordinador y médico, en cualquiera o en todo el municipio.
    val limitadoAlSuyo = rol == Rol.ADMIN_ALBERGUE || rol == Rol.BRIGADISTA
    val propio = AlberguesCache.porId(albergueIdPropio)?.nombre
    val opciones = if (limitadoAlSuyo) listOfNotNull(propio) else listOf(UBICACION_MUNICIPIO) + ALBERGUES

    var nivel by remember { mutableStateOf(NivelAlerta.ALTA) }
    var sindrome by remember { mutableStateOf("otro") }
    var titulo by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf("") }
    var ubicacion by remember { mutableStateOf(if (limitadoAlSuyo) propio.orEmpty() else "") }
    var intento by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancelar,
        containerColor = Color.White,
        title = { Text("Nueva alerta") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Nivel", color = TextoOscuro, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NivelAlerta.entries.forEach {
                        ChipSeleccion(it.etiqueta, nivel == it, { nivel = it }, it.color)
                    }
                }
                CampoFormulario(
                    etiqueta = "Descripción del riesgo",
                    valor = titulo,
                    onCambio = { if (it.length <= MAXIMO_TITULO) titulo = it },
                    placeholder = "Ej. Agua no segura para consumo",
                    obligatorio = true,
                    error = if (intento && titulo.isBlank()) "Escribe una descripción" else null
                )
                Selector(
                    etiqueta = "Tipo de riesgo",
                    opciones = SINDROMES_ALERTA.map { etiquetaSindromeAlerta(it) },
                    seleccion = etiquetaSindromeAlerta(sindrome),
                    onSeleccion = { e -> sindrome = SINDROMES_ALERTA.first { etiquetaSindromeAlerta(it) == e } }
                )
                Selector(
                    etiqueta = "Ubicación",
                    opciones = opciones,
                    seleccion = ubicacion,
                    onSeleccion = { ubicacion = it },
                    obligatorio = true,
                    error = if (intento && ubicacion.isBlank()) "Selecciona dónde ocurre" else null
                )
                CampoFormulario(
                    etiqueta = "Detalles (opcional)",
                    valor = descripcion,
                    onCambio = { descripcion = it },
                    minLineas = 2
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                intento = true
                if (titulo.isNotBlank() && ubicacion.isNotBlank()) {
                    val albergueId = if (ubicacion == UBICACION_MUNICIPIO) null else AlberguesCache.porNombre(ubicacion)?.id
                    onCrear(nivel, sindrome, titulo, albergueId, descripcion.takeIf { it.isNotBlank() })
                }
            }) { Text("Crear", color = AzulSigep, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}
