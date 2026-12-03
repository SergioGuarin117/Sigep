package com.example.sigep.view

import com.example.sigep.controller.ReportesController
import com.example.sigep.controller.ResultadoExportar
import com.example.sigep.controller.ResultadoRed
import com.example.sigep.model.*
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DIA_MS = 24L * 60 * 60 * 1000
private val PERIODOS = listOf(7, 30)

private fun inicioDeDia(offsetDias: Int): Long {
    val c = Calendar.getInstance()
    c.add(Calendar.DAY_OF_YEAR, -offsetDias)
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

private fun fechaIso(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

/** Respaldo sin conexión: el mismo resumen del servidor, calculado con los datos guardados en el teléfono. */
private fun resumenLocal(repo: RepositorioSigep, dias: Int): ResumenReporteRespuesta {
    val ahora = System.currentTimeMillis()
    val pacientes = repo.pacientes
    val activos = pacientes.filter { !it.cerrado }
    val alertas = repo.alertas
    val inicios = (dias - 1 downTo 0).map { inicioDeDia(it) }
    val porDia = inicios.map { inicio ->
        DiaCasosDto(fechaIso(inicio), pacientes.count { it.creadoEn >= inicio && it.creadoEn < inicio + DIA_MS })
    }
    fun nivel(t: Triage) = activos.count { it.nivel == t }
    val activas = alertas.filter { it.estado != EstadoAlerta.RESUELTA }
    return ResumenReporteRespuesta(
        alcance = null,
        periodo = PeriodoReporteDto(fechaIso(inicios.first()), fechaIso(inicios.last()), dias, null),
        casos = CasosReporteDto(
            registrados = pacientes.size,
            activos = activos.size,
            cerrados = pacientes.size - activos.size,
            nuevos_24h = pacientes.count { ahora - it.creadoEn <= DIA_MS },
            sin_evaluacion = pacientes.count { it.triage == null },
            en_periodo = porDia.sumOf { it.casos ?: 0 },
            requieren_traslado = activos.count { it.triage?.requiereTraslado == true },
            por_dia = porDia
        ),
        triage_activos = TriageActivosDto(
            verde = nivel(Triage.VERDE), amarillo = nivel(Triage.AMARILLO), rojo = nivel(Triage.ROJO), negro = nivel(Triage.NEGRO),
            sin_nivel = 0 // en el telefono todo caso evaluado tiene nivel (el sugerido o el confirmado)
        ),
        sindromes_activos = SindromesActivosDto(
            febril = activos.count { it.triage?.sindrome == Sindrome.FEBRIL },
            gastrointestinal = activos.count { it.triage?.sindrome == Sindrome.GASTROINTESTINAL },
            respiratorio = activos.count { it.triage?.sindrome == Sindrome.RESPIRATORIO },
            trauma = activos.count { it.triage?.sindrome == Sindrome.TRAUMA },
            otro = activos.count { it.triage?.sindrome == Sindrome.OTRO }
        ),
        alertas = AlertasReporteDto(
            AlertasActivasDto(
                critica = activas.count { it.nivel == NivelAlerta.CRITICA },
                alta = activas.count { it.nivel == NivelAlerta.ALTA },
                moderada = activas.count { it.nivel == NivelAlerta.MODERADA }
            ),
            resueltas = alertas.size - activas.size
        )
    )
}

@Composable
fun ContenidoReportes(repo: RepositorioSigep, rol: Rol, onMensaje: (String) -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var verResumen by remember { mutableStateOf(false) }
    var periodo by rememberSaveable { mutableIntStateOf(0) }
    var datos by remember { mutableStateOf<ResumenReporteRespuesta?>(null) }
    var delServidor by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    val dias = PERIODOS[periodo]

    // Los datos del servidor mandan; sin conexion (o sin permiso) se calcula con lo guardado en el telefono.
    LaunchedEffect(dias, repo.pacientes.size, repo.alertas.size) {
        when (val r = ReportesController.resumen(dias)) {
            is ResultadoRed.Exito -> { datos = r.datos; delServidor = true }
            else -> { datos = resumenLocal(repo, dias); delServidor = false }
        }
    }
    val resumen = datos ?: resumenLocal(repo, dias)
    val casos = resumen.casos
    val porDia = casos?.por_dia.orEmpty()
    val maximo = (porDia.maxOfOrNull { it.casos ?: 0 } ?: 0).coerceAtLeast(1)
    val ahora = System.currentTimeMillis()
    val generado = formatoFechaLarga(ahora)
    val hoyIso = fechaIso(ahora)

    fun exportar(conjunto: ConjuntoReporte, formato: FormatoReporte) {
        if (ocupado != null) return
        alcance.launch {
            ocupado = "${conjunto.valor}-${formato.valor}"
            when (val r = ReportesController.exportar(conjunto, formato)) {
                is ResultadoExportar.Exito -> {
                    val nombre = nombreArchivoReporte(conjunto.valor, formato.extension, hoyIso)
                    val archivo = withContext(Dispatchers.IO) { guardarReporte(contexto, nombre, r.bytes) }
                    compartirArchivo(contexto, archivo, formato.mime, "SIGEP · ${conjunto.etiqueta}")
                }
                ResultadoExportar.SinPermiso -> onMensaje("Tu rol no puede descargar este reporte.")
                ResultadoExportar.SinConexion -> onMensaje("Sin conexión con el servidor. No se pudo descargar el archivo.")
                is ResultadoExportar.Falla -> onMensaje(r.mensaje)
            }
            ocupado = null
        }
    }

    fun compartirPdf() {
        if (ocupado != null) return
        alcance.launch {
            ocupado = "pdf"
            try {
                val lineas = lineasInforme(resumen, generado, incluirDias = false)
                val bytes = withContext(Dispatchers.Default) { generarPdfInforme(lineas, porDia) }
                val nombre = nombreArchivoReporte("informe-de-situacion", "pdf", hoyIso)
                val archivo = withContext(Dispatchers.IO) { guardarReporte(contexto, nombre, bytes) }
                compartirArchivo(contexto, archivo, "application/pdf", "SIGEP · Informe de situación")
            } catch (e: Exception) {
                android.util.Log.e("SIGEP", "No se pudo generar el PDF", e)
                onMensaje("No se pudo generar el PDF.")
            }
            ocupado = null
        }
    }

    val textoSituacion = lineasInforme(resumen, generado).let { textoInforme(it) }
    val exportables = conjuntosExportables(rol)
    val sinServidor = !delServidor

    Column(Modifier.fillMaxSize()) {
        BarraContexto()
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Balance de situación y documentos de coordinación", color = TextoSuave, fontSize = 12.sp)

            Tarjeta(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${fechaCorta(resumen.periodo?.desde)} – ${fechaCorta(resumen.periodo?.hasta)}",
                            color = TextoOscuro,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (resumen.alcance == "albergue") "Solo tu albergue" else if (delServidor) "Toda la red" else "Datos guardados en este teléfono",
                            color = TextoSuave,
                            fontSize = 11.sp
                        )
                    }
                    Pastilla(if (delServidor) "En línea" else "Sin conexión", if (delServidor) AzulSigep else TextoSuave)
                }
            }

            Segmento(PERIODOS.map { "Últimos $it días" }, periodo) { periodo = it }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TarjetaResumen((casos?.registrados ?: 0).toString(), "Casos registrados", Modifier.weight(1f))
                TarjetaResumen((casos?.activos ?: 0).toString(), "Activos al corte", Modifier.weight(1f))
                TarjetaResumen((casos?.cerrados ?: 0).toString(), "Cerrados", Modifier.weight(1f))
            }

            Tarjeta(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Casos nuevos por día",
                            color = TextoOscuro,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${casos?.en_periodo ?: 0} en el período", color = TextoSuave, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    val corto = porDia.size <= 10
                    Row(
                        Modifier.fillMaxWidth().height(140.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (corto) 8.dp else 2.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        porDia.forEachIndexed { i, d ->
                            val n = d.casos ?: 0
                            val esHoy = i == porDia.lastIndex
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                if (corto) {
                                    Text(n.toString(), color = TextoOscuro, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(4.dp))
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(alturaBarra(n, maximo).dp)
                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                        .background(if (esHoy) AzulSigep else Color(0xFFC3CFE8))
                                )
                                if (corto) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(inicialDia(d.dia), color = TextoSuave, fontSize = 11.sp, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                    if (!corto && porDia.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fechaCorta(porDia.first().dia), color = TextoSuave, fontSize = 11.sp)
                            Text(fechaCorta(porDia.last().dia), color = TextoSuave, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = BordeSuave)
                    Text(
                        "${casos?.nuevos_24h ?: 0} en las últimas 24 h · Corte $generado",
                        color = TextoSuave,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            val t = resumen.triage_activos
            val s = resumen.sindromes_activos
            val activas = resumen.alertas?.activas
            Tarjeta(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Casos activos por triage", color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    FilaCifra("Rojo", (t?.rojo ?: 0).toString())
                    FilaCifra("Amarillo", (t?.amarillo ?: 0).toString())
                    FilaCifra("Verde", (t?.verde ?: 0).toString())
                    FilaCifra("Negro", (t?.negro ?: 0).toString())
                    FilaCifra("Sin evaluación clínica", (casos?.sin_evaluacion ?: 0).toString())
                    FilaCifra("Requieren traslado", (casos?.requieren_traslado ?: 0).toString())
                    HorizontalDivider(color = BordeSuave, modifier = Modifier.padding(vertical = 8.dp))
                    Text("Síndromes (casos activos)", color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    FilaCifra("Febril", (s?.febril ?: 0).toString())
                    FilaCifra("Diarreico agudo", (s?.gastrointestinal ?: 0).toString())
                    FilaCifra("Respiratorio agudo", (s?.respiratorio ?: 0).toString())
                    FilaCifra("Trauma o lesión", (s?.trauma ?: 0).toString())
                    FilaCifra("Otro / sin clasificar", (s?.otro ?: 0).toString())
                    HorizontalDivider(color = BordeSuave, modifier = Modifier.padding(vertical = 8.dp))
                    FilaCifra(
                        "Alertas activas",
                        "${(activas?.critica ?: 0) + (activas?.alta ?: 0) + (activas?.moderada ?: 0)} · resueltas ${resumen.alertas?.resueltas ?: 0}"
                    )
                }
            }

            val total = 2 + exportables.size
            TituloSeccion("Informes disponibles", "$total documentos")
            Tarjeta(Modifier.fillMaxWidth()) {
                FilaInforme(
                    titulo = "Informe de situación",
                    detalle = "Pacientes, síndromes y alertas · con gráfico",
                    acciones = listOf(
                        AccionInforme(if (ocupado == "pdf") "…" else "PDF") { compartirPdf() },
                        AccionInforme("Texto") { compartir(contexto, "SIGEP · Informe de situación", textoSituacion) }
                    )
                )
                exportables.forEach { conjunto ->
                    HorizontalDivider(color = BordeSuave)
                    FilaInforme(
                        titulo = conjunto.etiqueta,
                        detalle = if (sinServidor) "Requiere conexión con el servidor" else conjunto.detalle,
                        acciones = FormatoReporte.entries.map { formato ->
                            AccionInforme(
                                if (ocupado == "${conjunto.valor}-${formato.valor}") "…" else formato.extension.uppercase(),
                                habilitado = !sinServidor && ocupado == null
                            ) { exportar(conjunto, formato) }
                        }
                    )
                }
                HorizontalDivider(color = BordeSuave)
                FilaInforme(
                    titulo = "Cobertura y despliegue de equipos",
                    detalle = "Equipos por albergue · texto",
                    acciones = listOf(AccionInforme("Compartir") { compartir(contexto, "SIGEP · Cobertura de equipos", resumenEquipos(repo)) })
                )
            }

            BotonPrimario("Ver resumen de situación", onClick = { verResumen = true })
            Text(
                "Los informes no incluyen nombres de pacientes.",
                color = TextoSuave,
                fontSize = 11.sp
            )
        }
    }

    if (verResumen) {
        val texto = textoSituacion + "\n\n" + resumenEquipos(repo)
        AlertDialog(
            onDismissRequest = { verResumen = false },
            containerColor = Color.White,
            title = { Text("Resumen de situación") },
            text = {
                Text(
                    texto,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = { compartir(contexto, "SIGEP · Resumen de situación", texto) }) {
                    Text("Compartir", color = AzulSigep, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { verResumen = false }) { Text("Cerrar") } }
        )
    }
}

/** Etiqueta a la izquierda y cifra a la derecha (tarjetas de balance). */
@Composable
private fun FilaCifra(etiqueta: String, valor: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, color = TextoSuave, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(valor, color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

private class AccionInforme(val texto: String, val habilitado: Boolean = true, val alPulsar: () -> Unit)

@Composable
private fun FilaInforme(titulo: String, detalle: String, acciones: List<AccionInforme>) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(detalle, color = TextoSuave, fontSize = 11.sp)
        }
        acciones.forEach { a ->
            TextButton(onClick = a.alPulsar, enabled = a.habilitado) {
                Text(a.texto, color = if (a.habilitado) AzulSigep else TextoSuave, fontSize = 13.sp)
            }
        }
    }
}

private fun compartir(contexto: Context, asunto: String, texto: String) {
    val intento = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, asunto)
        putExtra(Intent.EXTRA_TEXT, texto)
    }
    contexto.startActivity(Intent.createChooser(intento, "Compartir informe"))
}

private fun resumenEquipos(repo: RepositorioSigep): String {
    val enCampo = repo.equipos.filter { it.estado == EstadoEquipo.EN_CAMPO }
    val cubiertos = ALBERGUES.count { a -> enCampo.any { it.albergue == a } }
    return buildString {
        appendLine("EQUIPOS")
        appendLine("- En campo: ${enCampo.size} de ${repo.equipos.size}")
        appendLine("- Albergues cubiertos: $cubiertos de ${ALBERGUES.size}")
        ALBERGUES.forEach { a ->
            val codigos = enCampo.filter { it.albergue == a }.joinToString(", ") { it.codigo }
            appendLine("  · $a: ${codigos.ifBlank { "sin equipo" }}")
        }
        append("- Reserva: ${repo.equipos.filter { it.estado == EstadoEquipo.DISPONIBLE }.joinToString(", ") { it.codigo }.ifBlank { "ninguno" }}")
    }
}
