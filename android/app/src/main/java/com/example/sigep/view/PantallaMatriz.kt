package com.example.sigep.view

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sigep.controller.MatrizController
import com.example.sigep.controller.ResultadoGenerar
import com.example.sigep.controller.ResultadoGuardar
import com.example.sigep.controller.ResultadoRed
import com.example.sigep.controller.mensajeFalla
import com.example.sigep.model.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val AmbarMatriz = Color(0xFFB8741A)

private fun colorEstado(estado: EstadoRecurso): Color = when (estado) {
    EstadoRecurso.DEFICIT -> RojoSigep
    EstadoRecurso.AJUSTADO -> AmbarMatriz
    EstadoRecurso.SUFICIENTE -> VerdeSigep
    EstadoRecurso.SIN_DATOS -> TextoSuave
}

private fun colorRecomendacion(estado: EstadoRecomendacion): Color = when (estado) {
    EstadoRecomendacion.SUGERIDA -> AzulSigep
    EstadoRecomendacion.APROBADA -> AmbarMatriz
    EstadoRecomendacion.EJECUTADA -> VerdeSigep
    EstadoRecomendacion.RECHAZADA -> TextoSuave
}

/** Color de un albergue en el mapa: rojo con alertas criticas, ambar con otras alertas o demanda de camas, azul sin presion. */
private fun colorAlbergue(a: AlbergueMatrizDto): Color {
    val alertas = a.alertas_activas
    val demanda = (a.demanda?.general ?: 0) + (a.demanda?.uci ?: 0) + (a.demanda?.urgencias ?: 0)
    return when {
        (alertas?.critica ?: 0) > 0 -> RojoSigep
        (alertas?.alta ?: 0) > 0 || (alertas?.moderada ?: 0) > 0 || demanda > 0 -> AmbarMatriz
        else -> AzulSigep
    }
}

private fun textoCeldaCama(c: CeldaCamaDto): String {
    val etiqueta = etiquetaTipoCama(c.tipo ?: "")
    return "$etiqueta: ${c.libres ?: 0} libres · demanda ${c.demanda ?: 0}"
}

/**
 * Matriz demanda vs. capacidad de la red, mapa y recomendaciones de recursos.
 * La ven el coordinador, el medico y el director de IPS; solo el coordinador genera y decide.
 */
@Composable
fun ContenidoMatriz(rol: Rol, onSalir: () -> Unit, onMensaje: (String) -> Unit) {
    var vista by rememberSaveable { mutableIntStateOf(0) }
    var matriz by remember { mutableStateOf<MatrizRespuesta?>(null) }
    var recomendaciones by remember { mutableStateOf<List<RecomendacionDto>>(emptyList()) }
    var sinCubrir by remember { mutableStateOf<List<SinCubrirDto>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var ocupado by remember { mutableStateOf(false) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var seleccion by remember { mutableStateOf<String?>(null) }
    val alcance = rememberCoroutineScope()
    val puedeDecidir = puedeDecidirRecomendaciones(rol)

    BackHandler(onBack = onSalir)

    suspend fun cargarRecomendaciones() {
        when (val r = MatrizController.recomendaciones()) {
            is ResultadoRed.Exito -> recomendaciones = r.datos.recomendaciones.orEmpty()
            else -> aviso = mensajeFalla(r)
        }
    }

    fun cargar() {
        alcance.launch {
            cargando = true
            aviso = null
            when (val r = MatrizController.matriz()) {
                is ResultadoRed.Exito -> matriz = r.datos
                else -> aviso = mensajeFalla(r)
            }
            cargarRecomendaciones()
            cargando = false
        }
    }
    LaunchedEffect(Unit) { cargar() }

    fun generar() {
        if (ocupado) return
        alcance.launch {
            ocupado = true
            when (val r = MatrizController.generar()) {
                is ResultadoGenerar.Exito -> {
                    sinCubrir = r.sinCubrir
                    onMensaje(resumenGeneracion(r.generadas, r.sinCubrir.size))
                    cargarRecomendaciones()
                    when (val m = MatrizController.matriz()) {
                        is ResultadoRed.Exito -> matriz = m.datos
                        else -> Unit
                    }
                }
                ResultadoGenerar.IaNoDisponible -> onMensaje("El servicio de IA no está disponible. Intenta más tarde.")
                ResultadoGenerar.EnCurso -> onMensaje("Ya hay una generación en curso. Intenta en unos segundos.")
                ResultadoGenerar.SinPermiso -> onMensaje("Solo el coordinador puede generar recomendaciones.")
                ResultadoGenerar.SinConexion -> onMensaje("Sin conexión con el servidor.")
                is ResultadoGenerar.Falla -> onMensaje(r.mensaje)
            }
            ocupado = false
        }
    }

    fun decidir(r: RecomendacionDto, estado: EstadoRecomendacion) {
        if (ocupado) return
        alcance.launch {
            ocupado = true
            onMensaje(
                when (val res = MatrizController.decidir(r.id, estado)) {
                    ResultadoGuardar.Exito -> "Recomendación ${estado.etiqueta.lowercase()}."
                    is ResultadoGuardar.Rechazado -> res.mensaje
                    ResultadoGuardar.SinConexion -> "Sin conexión: no se guardó el cambio."
                }
            )
            cargarRecomendaciones()
            ocupado = false
        }
    }

    val pendientes = recomendaciones.count { EstadoRecomendacion.desdeValor(it.estado) == EstadoRecomendacion.SUGERIDA }

    Column(Modifier.fillMaxSize()) {
        BarraContexto()
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Segmento(listOf("Matriz", "Mapa", "Sugerencias · $pendientes"), vista) { vista = it }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    matriz?.generada_en?.let { "Actualizada ${formatoIso(it)}" } ?: "Demanda de los albergues frente a la capacidad de la red",
                    color = TextoSuave, fontSize = 12.sp, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { cargar() }, enabled = !cargando) {
                    Text(if (cargando) "Actualizando…" else "Actualizar", color = AzulSigep, fontSize = 12.sp)
                }
            }
            aviso?.let { BannerInfo(it) }

            val datos = matriz
            when {
                vista == 2 -> Sugerencias(
                    recomendaciones = recomendaciones,
                    sinCubrir = sinCubrir,
                    puedeDecidir = puedeDecidir,
                    ocupado = ocupado,
                    onGenerar = { generar() },
                    onDecidir = { r, e -> decidir(r, e) }
                )
                datos == null -> {
                    if (!cargando && aviso == null) Text("Sin datos todavía.", color = TextoSuave, fontSize = 13.sp)
                }
                vista == 0 -> VistaMatriz(datos)
                else -> VistaMapa(datos, seleccion) { seleccion = it }
            }
        }
    }
}

// ---------------------------------------------------------------- matriz

@Composable
private fun VistaMatriz(m: MatrizRespuesta) {
    val resumen = m.resumen
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TarjetaResumen("${resumen?.ips_en_deficit ?: 0}/${resumen?.ips ?: 0}", "IPS en déficit", Modifier.weight(1f))
        TarjetaResumen("${resumen?.demanda_camas ?: 0}", "Camas requeridas", Modifier.weight(1f))
        TarjetaResumen("${resumen?.albergues_sin_ips ?: 0}", "Sin IPS cercana", Modifier.weight(1f))
    }

    TituloSeccion("Demanda vs. capacidad")
    Tarjeta(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            m.recursos.orEmpty().forEach { r ->
                val estado = EstadoRecurso.desdeValor(r.estado)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(r.etiqueta ?: "Recurso", color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${r.libres ?: 0} libres de ${r.total ?: 0} · demanda ${r.demanda ?: 0} · balance ${r.balance ?: 0}",
                            color = TextoSuave, fontSize = 12.sp
                        )
                    }
                    Pastilla(estado.etiqueta, colorEstado(estado))
                }
            }
        }
    }

    TituloSeccion("Por IPS")
    m.ips.orEmpty().sortedByDescending { EstadoRecurso.desdeValor(it.estado).gravedad }.forEach { ips ->
        val estado = EstadoRecurso.desdeValor(ips.estado)
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        ips.ips ?: "IPS", color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Pastilla(estado.etiqueta, colorEstado(estado))
                }
                ips.camas.orEmpty().filter { EstadoRecurso.desdeValor(it.estado) != EstadoRecurso.SIN_DATOS }.forEach { c ->
                    val e = EstadoRecurso.desdeValor(c.estado)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(textoCeldaCama(c), color = TextoOscuro, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(e.etiqueta, color = colorEstado(e), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                val bajos = ips.inventario?.items_bajo_minimo ?: 0
                Text(
                    if (bajos > 0) "Inventario: $bajos ítem(s) bajo el mínimo" else "Inventario: sin faltantes",
                    color = if (bajos > 0) AmbarMatriz else TextoSuave, fontSize = 12.sp
                )
                ips.personal?.let {
                    Text("Personal: ${it.disponibles ?: 0} disponibles de ${it.total ?: 0}", color = TextoSuave, fontSize = 12.sp)
                }
            }
        }
    }

    TituloSeccion("Demanda de los albergues")
    m.albergues.orEmpty().forEach { a -> TarjetaAlbergue(a) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaAlbergue(a: AlbergueMatrizDto) {
    val d = a.demanda
    val alertas = a.alertas_activas
    Tarjeta(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.albergue ?: "Albergue", color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${a.personas_alojadas ?: 0} alojados", color = TextoSuave, fontSize = 12.sp)
            }
            val ips = a.ips_asignada
            Text(
                if (ips?.nombre != null) {
                    "IPS más cercana: ${ips.nombre}" + (textoDistancia(ips.distancia_m)?.let { " · $it" } ?: "")
                } else "Sin IPS cercana (falta ubicación)",
                color = TextoSuave, fontSize = 12.sp
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if ((d?.uci ?: 0) > 0) Pastilla("UCI ${d?.uci}", RojoSigep)
                if ((d?.urgencias ?: 0) > 0) Pastilla("Urgencias ${d?.urgencias}", AmbarMatriz)
                if ((d?.general ?: 0) > 0) Pastilla("Cama general ${d?.general}", AzulSigep)
                if ((alertas?.critica ?: 0) > 0) Pastilla("${alertas?.critica} alerta(s) crítica(s)", RojoSigep)
                if ((alertas?.alta ?: 0) > 0) Pastilla("${alertas?.alta} alerta(s) alta(s)", AmbarMatriz)
                if ((a.personal_requerido ?: 0) > 0) Pastilla("Pide ${a.personal_requerido} de enfermería", AzulSigep)
            }
            if ((d?.uci ?: 0) + (d?.urgencias ?: 0) + (d?.general ?: 0) == 0 && (alertas?.critica ?: 0) + (alertas?.alta ?: 0) == 0) {
                Text("Sin demanda de camas ni alertas graves.", color = TextoSuave, fontSize = 12.sp)
            }
        }
    }
}

// ---------------------------------------------------------------- mapa

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VistaMapa(m: MatrizRespuesta, seleccion: String?, onSeleccion: (String?) -> Unit) {
    val ips = m.ips.orEmpty().filter { it.latitud != null && it.longitud != null }
    val albergues = m.albergues.orEmpty().filter { it.latitud != null && it.longitud != null }
    if (ips.isEmpty() && albergues.isEmpty()) {
        BannerInfo("Ninguna IPS ni albergue tiene ubicación registrada, así que no se puede dibujar el mapa.")
        return
    }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .border(1.dp, BordeSuave, RoundedCornerShape(12.dp))
    ) {
        val densidad = LocalDensity.current
        val anchoPx = with(densidad) { maxWidth.toPx() }
        val altoPx = with(densidad) { maxHeight.toPx() }
        val margen = with(densidad) { 44.dp.toPx() }
        val coordenadas = ips.map { it.latitud!! to it.longitud!! } + albergues.map { it.latitud!! to it.longitud!! }
        val puntos = proyectarPuntos(coordenadas, anchoPx, altoPx, margen)
        val puntosIps = puntos.take(ips.size)
        val puntosAlbergues = puntos.drop(ips.size)

        // Linea punteada de cada albergue hacia la IPS que le toca.
        Canvas(Modifier.fillMaxSize()) {
            albergues.forEachIndexed { i, a ->
                val destino = ips.indexOfFirst { it.ips_id == a.ips_asignada?.id }
                if (destino >= 0) {
                    drawLine(
                        color = Color(0xFFB9C2D6),
                        start = Offset(puntosAlbergues[i].x, puntosAlbergues[i].y),
                        end = Offset(puntosIps[destino].x, puntosIps[destino].y),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                    )
                }
            }
        }

        ips.forEachIndexed { i, p ->
            val clave = "ips:${p.ips_id}"
            Marcador(
                punto = puntosIps[i],
                letra = "H",
                nombre = p.ips ?: "IPS",
                color = colorEstado(EstadoRecurso.desdeValor(p.estado)),
                cuadrado = true,
                elegido = seleccion == clave,
                onClick = { onSeleccion(if (seleccion == clave) null else clave) }
            )
        }
        albergues.forEachIndexed { i, a ->
            val clave = "alb:${a.albergue_id}"
            Marcador(
                punto = puntosAlbergues[i],
                letra = "A",
                nombre = a.albergue ?: "Albergue",
                color = colorAlbergue(a),
                cuadrado = false,
                elegido = seleccion == clave,
                onClick = { onSeleccion(if (seleccion == clave) null else clave) }
            )
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Pastilla("H · IPS (color = estado)", AzulSigep)
        Pastilla("A · Albergue (color = presión)", AzulSigep)
        Pastilla("Línea: IPS que atiende", TextoSuave)
    }

    val ipsElegida = ips.firstOrNull { "ips:${it.ips_id}" == seleccion }
    val albergueElegido = albergues.firstOrNull { "alb:${it.albergue_id}" == seleccion }
    when {
        ipsElegida != null -> Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val estado = EstadoRecurso.desdeValor(ipsElegida.estado)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(ipsElegida.ips ?: "IPS", color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Pastilla(estado.etiqueta, colorEstado(estado))
                }
                ipsElegida.camas.orEmpty().filter { EstadoRecurso.desdeValor(it.estado) != EstadoRecurso.SIN_DATOS }.forEach {
                    Text(textoCeldaCama(it), color = TextoSuave, fontSize = 12.sp)
                }
            }
        }
        albergueElegido != null -> TarjetaAlbergue(albergueElegido)
        else -> Text("Toca una IPS o un albergue para ver su detalle.", color = TextoSuave, fontSize = 12.sp)
    }
}

/** Marcador del mapa: la figura se centra en [punto] y el nombre queda debajo. */
@Composable
private fun Marcador(
    punto: PuntoMapa,
    letra: String,
    nombre: String,
    color: Color,
    cuadrado: Boolean,
    elegido: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .offset { IntOffset((punto.x - 44.dp.toPx()).roundToInt(), (punto.y - 13.dp.toPx()).roundToInt()) },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(if (cuadrado) RoundedCornerShape(6.dp) else CircleShape)
                .background(color)
                .border(if (elegido) 3.dp else 1.dp, if (elegido) TextoOscuro else Color.White, if (cuadrado) RoundedCornerShape(6.dp) else CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(letra, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            nombre, color = TextoOscuro, fontSize = 10.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 2
        )
    }
}

// ---------------------------------------------------------------- sugerencias

@Composable
private fun Sugerencias(
    recomendaciones: List<RecomendacionDto>,
    sinCubrir: List<SinCubrirDto>,
    puedeDecidir: Boolean,
    ocupado: Boolean,
    onGenerar: () -> Unit,
    onDecidir: (RecomendacionDto, EstadoRecomendacion) -> Unit
) {
    if (puedeDecidir) {
        BotonPrimario(if (ocupado) "Trabajando…" else "Generar recomendaciones", onClick = onGenerar, enabled = !ocupado)
        Text(
            "La IA reparte lo que sobra en unas IPS hacia lo que falta en otras, empezando por lo más cercano. Tú decides qué se aprueba.",
            color = TextoSuave, fontSize = 12.sp
        )
    } else {
        BannerInfo("Solo el coordinador genera y decide las recomendaciones. Aquí puedes consultarlas.")
    }

    if (sinCubrir.isNotEmpty()) {
        TituloSeccion("Sin cubrir")
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sinCubrir.forEach { Text("• " + textoSinCubrir(it.recurso, it.centro, it.faltante), color = TextoOscuro, fontSize = 12.sp) }
                Text("Ningún centro tiene excedente para estos faltantes: requieren apoyo externo.", color = TextoSuave, fontSize = 11.sp)
            }
        }
    }

    if (recomendaciones.isEmpty()) {
        Text("Aún no hay recomendaciones.", color = TextoSuave, fontSize = 13.sp)
        return
    }
    recomendaciones
        .sortedWith(compareBy<RecomendacionDto> { ordenRecomendacion(EstadoRecomendacion.desdeValor(it.estado)) }.thenByDescending { it.id })
        .forEach { r ->
            val estado = EstadoRecomendacion.desdeValor(r.estado)
            Tarjeta(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(etiquetaTipoRecurso(r.tipo), color = TextoSuave, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Pastilla(estado.etiqueta, colorRecomendacion(estado))
                    }
                    Text(
                        textoRecomendacion(r.tipo, r.descripcion, r.cantidad, r.origen?.nombre, r.destino?.nombre),
                        color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp
                    )
                    r.justificacion?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = TextoSuave, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    milisDesdeIso(r.generada_en)?.let { Text("Generada ${hace(it).replaceFirstChar { c -> c.lowercase() }}", color = TextoSuave, fontSize = 11.sp) }
                    val decisiones = if (puedeDecidir) decisionesPosibles(estado) else emptyList()
                    if (decisiones.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            decisiones.forEach { d ->
                                if (d == EstadoRecomendacion.RECHAZADA) {
                                    OutlinedButton(
                                        onClick = { onDecidir(r, d) }, enabled = !ocupado, modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) { Text(accionDecision(d), color = RojoSigep, fontSize = 13.sp) }
                                } else {
                                    Button(
                                        onClick = { onDecidir(r, d) }, enabled = !ocupado, modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = AzulSigep)
                                    ) { Text(accionDecision(d), fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }
}

// ---------------------------------------------------------------- indicadores en Inicio

/**
 * Indicadores de la red para el tablero de Inicio (coordinador, medico y director de IPS):
 * IPS en deficit, UCI libres frente a la demanda y recomendaciones por decidir. Si falla, solo se omite.
 */
@Composable
fun IndicadoresRed(onAbrirMatriz: () -> Unit) {
    var matriz by remember { mutableStateOf<MatrizRespuesta?>(null) }
    var sugeridas by remember { mutableStateOf<Int?>(null) }
    var fallo by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        when (val r = MatrizController.matriz()) {
            is ResultadoRed.Exito -> { matriz = r.datos; fallo = false }
            else -> fallo = true
        }
        val rec = MatrizController.recomendaciones()
        if (rec is ResultadoRed.Exito) sugeridas = rec.datos.sugeridas
    }

    TituloSeccion("Matriz de recursos", "Abrir") { onAbrirMatriz() }
    val m = matriz
    if (m == null) {
        Text(
            if (fallo) "No se pudo cargar la matriz. Toca «Abrir» para reintentar." else "Calculando…",
            color = TextoSuave, fontSize = 12.sp
        )
        return
    }
    val uci = m.recursos.orEmpty().firstOrNull { it.clave == "uci" }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TarjetaResumen(
            "${m.resumen?.ips_en_deficit ?: 0}/${m.resumen?.ips ?: 0}", "IPS en déficit", Modifier.weight(1f), onClick = onAbrirMatriz
        )
        TarjetaResumen(
            "${uci?.libres ?: 0}/${uci?.demanda ?: 0}", "UCI libres / demanda", Modifier.weight(1f), onClick = onAbrirMatriz
        )
        TarjetaResumen(
            "${sugeridas ?: 0}", "Por decidir", Modifier.weight(1f), onClick = onAbrirMatriz
        )
    }
}
