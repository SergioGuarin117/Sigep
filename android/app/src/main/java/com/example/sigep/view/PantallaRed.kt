package com.example.sigep.view

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sigep.controller.RedController
import com.example.sigep.controller.ResultadoGuardar
import com.example.sigep.controller.ResultadoRed
import com.example.sigep.controller.mensajeFalla
import com.example.sigep.model.*
import kotlinx.coroutines.launch

private val AmarilloSigep = Color(0xFFB8741A)

private fun colorSemaforo(n: NivelSemaforo): Color = when (n) {
    NivelSemaforo.ROJO -> RojoSigep
    NivelSemaforo.AMARILLO -> AmarilloSigep
    NivelSemaforo.VERDE -> VerdeSigep
    NivelSemaforo.SIN_DATOS -> TextoSuave
}

private fun colorRiesgo(n: NivelRiesgo): Color = when (n) {
    NivelRiesgo.ALTO -> RojoSigep
    NivelRiesgo.MEDIO -> AmarilloSigep
    NivelRiesgo.BAJO -> VerdeSigep
    NivelRiesgo.SIN_DATOS -> TextoSuave
}

private fun colorFactor(valor: String?): Color = when (valor) {
    "alto" -> RojoSigep
    "medio" -> AmarilloSigep
    "bajo" -> VerdeSigep
    else -> TextoSuave
}

/** Color de una barra de ocupacion (camas): rojo desde 90 %, ambar desde 75 %. */
private fun colorOcupacion(porcentaje: Int?): Color = when {
    porcentaje == null -> TextoSuave
    porcentaje >= 90 -> RojoSigep
    porcentaje >= 75 -> AmarilloSigep
    else -> VerdeSigep
}

@Composable
private fun BarraOcupacion(porcentaje: Int?) {
    LinearProgressIndicator(
        progress = { ((porcentaje ?: 0) / 100f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = colorOcupacion(porcentaje),
        trackColor = AzulClaro
    )
}

/**
 * Red asistencial: capacidad de las IPS (camas, inventario, personal) y riesgo sanitario de los albergues.
 * Todos los roles la ven; solo editan quienes indican las reglas de CapacidadReglas.kt.
 */
@Composable
fun ContenidoRed(rol: Rol, albergueId: Long?, ipsId: Long?, onSalir: (() -> Unit)? = null) {
    var vista by rememberSaveable { mutableIntStateOf(0) }
    var ipsAbierta by rememberSaveable { mutableStateOf<Long?>(null) }
    var albergueAbierto by remember { mutableStateOf<RiesgoAlbergueDto?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }

    // El boton atras cierra primero el detalle y despues la pantalla (cuando se abrio desde Inicio).
    BackHandler(enabled = ipsAbierta != null || albergueAbierto != null || onSalir != null) {
        when {
            ipsAbierta != null -> ipsAbierta = null
            albergueAbierto != null -> albergueAbierto = null
            else -> onSalir?.invoke()
        }
    }

    Column(Modifier.fillMaxSize()) {
        BarraContexto()
        val enDetalle = ipsAbierta != null || albergueAbierto != null
        if (!enDetalle) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                Segmento(listOf("Hospitales", "Albergues"), vista) { vista = it; aviso = null }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            aviso?.let { BannerInfo(it) }
            val ips = ipsAbierta
            val albergue = albergueAbierto
            when {
                ips != null -> DetalleIps(
                    ipsId = ips,
                    puedeEditar = puedeEditarIps(rol, ipsId, ips),
                    onVolver = { ipsAbierta = null },
                    onAviso = { aviso = it }
                )
                albergue != null -> DetalleRiesgo(
                    albergue = albergue,
                    puedeRegistrar = puedeRegistrarRiesgo(rol, albergueId, albergue.albergue_id),
                    onVolver = { albergueAbierto = null },
                    onAviso = { aviso = it }
                )
                vista == 0 -> ListaIps(onAbrir = { ipsAbierta = it })
                else -> ListaRiesgo(
                    puedeCrear = puedeCrearAlbergue(rol),
                    onAbrir = { albergueAbierto = it },
                    onAviso = { aviso = it }
                )
            }
        }
    }
}

// ======================= HOSPITALES =======================

@Composable
private fun ListaIps(onAbrir: (Long) -> Unit) {
    var lista by remember { mutableStateOf<List<IpsResumenDto>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val r = RedController.listarIps()
        if (r is ResultadoRed.Exito) lista = r.datos
        error = mensajeFalla(r)
        cargando = false
    }

    Text("Capacidad de la red hospitalaria en tiempo real", color = TextoSuave, fontSize = 12.sp)
    error?.let { Text(it, color = RojoSigep, fontSize = 13.sp) }
    if (cargando) Text("Cargando…", color = TextoSuave, fontSize = 13.sp)
    if (!cargando && error == null && lista.isEmpty()) {
        Text("Aún no hay IPS registradas.", color = TextoSuave, fontSize = 13.sp)
    }

    if (lista.isNotEmpty()) {
        val activas = lista.filter { it.activo }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(NivelSemaforo.ROJO, NivelSemaforo.AMARILLO, NivelSemaforo.VERDE).forEach { n ->
                TarjetaResumen(
                    activas.count { NivelSemaforo.desdeValor(it.semaforo.nivel) == n }.toString(),
                    n.etiqueta.substringBefore(" ·"),
                    Modifier.weight(1f)
                )
            }
        }
    }

    lista.forEach { ips ->
        val semaforo = NivelSemaforo.desdeValor(ips.semaforo.nivel)
        Tarjeta(Modifier.fillMaxWidth(), onClick = { onAbrir(ips.id) }) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ips.nombre, color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        val detalle = listOfNotNull(
                            ips.nivel_atencion?.let { "Nivel $it" },
                            ips.direccion?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (detalle.isNotEmpty()) Text(detalle, color = TextoSuave, fontSize = 12.sp)
                    }
                    Pastilla(semaforo.etiqueta.substringBefore(" ·"), colorSemaforo(semaforo))
                }
                if (ips.camas.total > 0) {
                    Row {
                        Text(
                            "Camas: ${ips.camas.ocupadas} de ${ips.camas.total} ocupadas",
                            color = TextoOscuro, fontSize = 12.sp, modifier = Modifier.weight(1f)
                        )
                        Text(
                            ips.camas.ocupacion_porcentaje?.let { "$it %" } ?: "",
                            color = colorOcupacion(ips.camas.ocupacion_porcentaje),
                            fontSize = 12.sp, fontWeight = FontWeight.Medium
                        )
                    }
                    BarraOcupacion(ips.camas.ocupacion_porcentaje)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        "Personal: ${ips.personal.disponibles}/${ips.personal.total} disp.",
                        color = TextoSuave, fontSize = 12.sp
                    )
                    if (ips.inventario_bajo_minimo > 0) {
                        Text(
                            "${ips.inventario_bajo_minimo} ítem(s) bajo el mínimo",
                            color = AmarilloSigep, fontSize = 12.sp, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetalleIps(ipsId: Long, puedeEditar: Boolean, onVolver: () -> Unit, onAviso: (String) -> Unit) {
    var detalle by remember { mutableStateOf<IpsDetalleDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var dialogo by remember { mutableStateOf<DialogoCapacidad?>(null) }
    val alcance = rememberCoroutineScope()

    LaunchedEffect(ipsId, recarga) {
        val r = RedController.detalleIps(ipsId)
        if (r is ResultadoRed.Exito) detalle = r.datos
        error = mensajeFalla(r)
    }

    fun guardar(accion: suspend () -> ResultadoGuardar, exito: String) {
        dialogo = null
        alcance.launch {
            when (val r = accion()) {
                ResultadoGuardar.Exito -> { onAviso(exito); recarga += 1 }
                is ResultadoGuardar.Rechazado -> onAviso(r.mensaje)
                ResultadoGuardar.SinConexion -> onAviso("Sin conexión: no se guardó el cambio.")
            }
        }
    }

    TextButton(onClick = onVolver) { Text("‹ Volver a hospitales", color = AzulSigep) }
    error?.let { Text(it, color = RojoSigep, fontSize = 13.sp) }
    val d = detalle ?: run {
        if (error == null) Text("Cargando…", color = TextoSuave, fontSize = 13.sp)
        return
    }
    val semaforo = NivelSemaforo.desdeValor(d.semaforo.nivel)

    Tarjeta(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.nombre, color = TextoOscuro, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pastilla(semaforo.etiqueta.substringBefore(" ·"), colorSemaforo(semaforo))
            }
            Text(semaforo.etiqueta.substringAfter("· ", ""), color = colorSemaforo(semaforo), fontSize = 12.sp)
            d.semaforo.motivos.forEach { Text("• $it", color = TextoOscuro, fontSize = 12.sp) }
        }
    }
    if (!puedeEditar) {
        BannerInfo("Solo lectura: únicamente el director de esta IPS o el coordinador pueden actualizar su capacidad.")
    }

    // ----- Camas -----
    TituloSeccion("Camas", if (puedeEditar && d.camas.size < TIPOS_CAMA.size) "Agregar tipo" else null) {
        dialogo = DialogoCapacidad.Cama(null, TIPOS_CAMA.filter { t -> d.camas.none { it.tipo == t } })
    }
    if (d.camas.isEmpty()) Text("Sin camas registradas.", color = TextoSuave, fontSize = 13.sp)
    d.camas.forEach { c ->
        Tarjeta(Modifier.fillMaxWidth(), onClick = if (puedeEditar) ({ dialogo = DialogoCapacidad.Cama(c, emptyList()) }) else null) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row {
                    Text(etiquetaTipoCama(c.tipo), color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        "${c.ocupadas} / ${c.total}" + (c.ocupacion_porcentaje?.let { " · $it %" } ?: ""),
                        color = colorOcupacion(c.ocupacion_porcentaje), fontSize = 12.sp, fontWeight = FontWeight.Medium
                    )
                }
                BarraOcupacion(c.ocupacion_porcentaje)
                Text("${c.disponibles} disponibles", color = TextoSuave, fontSize = 11.sp)
            }
        }
    }

    // ----- Inventario -----
    TituloSeccion("Inventario crítico", if (puedeEditar) "Agregar" else null) {
        dialogo = DialogoCapacidad.Inventario(null)
    }
    if (d.inventario.isEmpty()) Text("Sin inventario registrado.", color = TextoSuave, fontSize = 13.sp)
    if (d.inventario.isNotEmpty()) {
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                d.inventario.forEachIndexed { i, item ->
                    if (i > 0) HorizontalDivider(color = BordeSuave)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (puedeEditar) Modifier.clickable { dialogo = DialogoCapacidad.Inventario(item) } else Modifier)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.nombre, color = TextoOscuro, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${etiquetaCategoria(item.categoria)} · mínimo ${item.stock_minimo} ${item.unidad}",
                                color = TextoSuave, fontSize = 11.sp
                            )
                        }
                        if (item.bajo_minimo) {
                            Pastilla("Bajo mínimo", AmarilloSigep)
                            Spacer(Modifier.padding(start = 8.dp))
                        }
                        Text(
                            "${item.cantidad}",
                            color = if (item.bajo_minimo) AmarilloSigep else TextoOscuro,
                            fontSize = 15.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    // ----- Personal -----
    TituloSeccion("Personal de salud", if (puedeEditar) "Agregar" else null) {
        dialogo = DialogoCapacidad.Personal(null)
    }
    if (d.personal.isEmpty()) Text("Sin personal registrado.", color = TextoSuave, fontSize = 13.sp)
    if (d.personal.isNotEmpty()) {
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                d.personal.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = BordeSuave)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (puedeEditar) Modifier.clickable { dialogo = DialogoCapacidad.Personal(p) } else Modifier)
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(p.perfil.replaceFirstChar { it.uppercase() }, color = TextoOscuro, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${p.disponibles} de ${p.total} disponibles", color = TextoSuave, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    when (val x = dialogo) {
        is DialogoCapacidad.Cama -> DialogoCama(
            actual = x.actual, tiposLibres = x.tiposLibres,
            onCancelar = { dialogo = null },
            onGuardar = { cuerpo -> guardar({ RedController.guardarCama(ipsId, cuerpo) }, "Camas actualizadas.") }
        )
        is DialogoCapacidad.Inventario -> DialogoInventario(
            actual = x.actual,
            onCancelar = { dialogo = null },
            onGuardar = { cuerpo -> guardar({ RedController.guardarInventario(ipsId, cuerpo) }, "Inventario actualizado.") }
        )
        is DialogoCapacidad.Personal -> DialogoPersonal(
            actual = x.actual,
            onCancelar = { dialogo = null },
            onGuardar = { cuerpo -> guardar({ RedController.guardarPersonal(ipsId, cuerpo) }, "Personal actualizado.") }
        )
        null -> Unit
    }
}

private sealed interface DialogoCapacidad {
    data class Cama(val actual: CamaDto?, val tiposLibres: List<String>) : DialogoCapacidad
    data class Inventario(val actual: ItemInventarioDto?) : DialogoCapacidad
    data class Personal(val actual: PersonalDto?) : DialogoCapacidad
}

@Composable
private fun MarcoDialogo(
    titulo: String,
    error: String?,
    onCancelar: () -> Unit,
    onGuardar: () -> Unit,
    contenido: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                contenido()
                error?.let { Text(it, color = RojoSigep, fontSize = 12.sp) }
            }
        },
        confirmButton = { TextButton(onClick = onGuardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun DialogoCama(
    actual: CamaDto?,
    tiposLibres: List<String>,
    onCancelar: () -> Unit,
    onGuardar: (CamaCuerpo) -> Unit
) {
    var tipo by remember { mutableStateOf(actual?.tipo ?: tiposLibres.firstOrNull().orEmpty()) }
    var total by remember { mutableStateOf(actual?.total?.toString().orEmpty()) }
    var ocupadas by remember { mutableStateOf(actual?.ocupadas?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    MarcoDialogo(
        titulo = if (actual == null) "Agregar camas" else etiquetaTipoCama(actual.tipo),
        error = error,
        onCancelar = onCancelar,
        onGuardar = {
            error = errorParteDeTotal(total, ocupadas, "Las ocupadas")
            if (error == null) onGuardar(CamaCuerpo(tipo, leerEntero(total)!!, leerEntero(ocupadas)!!))
        }
    ) {
        if (actual == null) {
            Selector(
                etiqueta = "Tipo de cama",
                opciones = tiposLibres.map { etiquetaTipoCama(it) },
                seleccion = if (tipo.isBlank()) "" else etiquetaTipoCama(tipo),
                onSeleccion = { e -> tipo = tiposLibres.first { etiquetaTipoCama(it) == e } }
            )
        }
        CampoFormulario("Total de camas", total, { total = it }, teclado = KeyboardType.Number)
        CampoFormulario("Ocupadas", ocupadas, { ocupadas = it }, teclado = KeyboardType.Number)
    }
}

@Composable
private fun DialogoInventario(
    actual: ItemInventarioDto?,
    onCancelar: () -> Unit,
    onGuardar: (InventarioCuerpo) -> Unit
) {
    var categoria by remember { mutableStateOf(actual?.categoria ?: CATEGORIAS_INVENTARIO.first()) }
    var nombre by remember { mutableStateOf(actual?.nombre.orEmpty()) }
    var unidad by remember { mutableStateOf(actual?.unidad.orEmpty()) }
    var cantidad by remember { mutableStateOf(actual?.cantidad?.toString().orEmpty()) }
    var minimo by remember { mutableStateOf(actual?.stock_minimo?.toString() ?: "0") }
    var error by remember { mutableStateOf<String?>(null) }

    MarcoDialogo(
        titulo = if (actual == null) "Agregar ítem" else actual.nombre,
        error = error,
        onCancelar = onCancelar,
        onGuardar = {
            val c = leerEntero(cantidad)
            val m = leerEntero(minimo)
            error = when {
                nombre.isBlank() -> "Escribe el nombre del ítem."
                c == null -> "La cantidad debe ser un número entero (0 o más)."
                m == null -> "El mínimo debe ser un número entero (0 o más)."
                else -> null
            }
            if (error == null) {
                onGuardar(InventarioCuerpo(categoria, nombre.trim(), c!!, m!!, unidad.trim().ifBlank { null }))
            }
        }
    ) {
        if (actual == null) {
            Selector(
                etiqueta = "Categoría",
                opciones = CATEGORIAS_INVENTARIO.map { etiquetaCategoria(it) },
                seleccion = etiquetaCategoria(categoria),
                onSeleccion = { e -> categoria = CATEGORIAS_INVENTARIO.first { etiquetaCategoria(it) == e } }
            )
            CampoFormulario("Nombre", nombre, { nombre = it }, placeholder = "Suero oral")
        }
        CampoFormulario("Unidad (opcional)", unidad, { unidad = it }, placeholder = "sobres, cajas…")
        CampoFormulario("Cantidad disponible", cantidad, { cantidad = it }, teclado = KeyboardType.Number)
        CampoFormulario("Stock mínimo", minimo, { minimo = it }, teclado = KeyboardType.Number)
    }
}

@Composable
private fun DialogoPersonal(
    actual: PersonalDto?,
    onCancelar: () -> Unit,
    onGuardar: (PersonalCuerpo) -> Unit
) {
    var perfil by remember { mutableStateOf(actual?.perfil.orEmpty()) }
    var total by remember { mutableStateOf(actual?.total?.toString().orEmpty()) }
    var disponibles by remember { mutableStateOf(actual?.disponibles?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    MarcoDialogo(
        titulo = if (actual == null) "Agregar perfil" else actual.perfil.replaceFirstChar { it.uppercase() },
        error = error,
        onCancelar = onCancelar,
        onGuardar = {
            error = if (perfil.isBlank()) "Escribe el perfil (por ejemplo, enfermería)."
            else errorParteDeTotal(total, disponibles, "Los disponibles")
            if (error == null) onGuardar(PersonalCuerpo(perfil.trim(), leerEntero(total)!!, leerEntero(disponibles)!!))
        }
    ) {
        if (actual == null) CampoFormulario("Perfil", perfil, { perfil = it }, placeholder = "Médico general")
        CampoFormulario("Total", total, { total = it }, teclado = KeyboardType.Number)
        CampoFormulario("Disponibles", disponibles, { disponibles = it }, teclado = KeyboardType.Number)
    }
}

// ======================= ALBERGUES =======================

@Composable
private fun ListaRiesgo(puedeCrear: Boolean, onAbrir: (RiesgoAlbergueDto) -> Unit, onAviso: (String) -> Unit) {
    var resumen by remember { mutableStateOf<ResumenRiesgoRespuesta?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var cargando by remember { mutableStateOf(true) }
    var recarga by remember { mutableIntStateOf(0) }
    var creando by remember { mutableStateOf(false) }
    val alcance = rememberCoroutineScope()

    LaunchedEffect(recarga) {
        val r = RedController.resumenRiesgo()
        if (r is ResultadoRed.Exito) resumen = r.datos
        error = mensajeFalla(r)
        cargando = false
    }

    if (creando) {
        DialogoAlbergue(
            onCancelar = { creando = false },
            onGuardar = { cuerpo ->
                creando = false
                alcance.launch {
                    when (val r = RedController.crearAlbergue(cuerpo)) {
                        ResultadoGuardar.Exito -> { onAviso("Albergue creado: ${cuerpo.nombre}."); recarga += 1 }
                        is ResultadoGuardar.Rechazado -> onAviso(r.mensaje)
                        ResultadoGuardar.SinConexion -> onAviso("Sin conexión: no se creó el albergue.")
                    }
                }
            }
        )
    }
    if (puedeCrear) BotonPrimario("Nuevo albergue", onClick = { creando = true })

    Text("Riesgo sanitario de los albergues activos (agua, hacinamiento y desechos)", color = TextoSuave, fontSize = 12.sp)
    error?.let { Text(it, color = RojoSigep, fontSize = 13.sp) }
    if (cargando) Text("Cargando…", color = TextoSuave, fontSize = 13.sp)

    val datos = resumen ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(NivelRiesgo.ALTO to "Alto", NivelRiesgo.MEDIO to "Medio", NivelRiesgo.BAJO to "Bajo").forEach { (n, t) ->
            TarjetaResumen((datos.conteo[n.valor] ?: 0).toString(), t, Modifier.weight(1f))
        }
    }
    if (datos.albergues.isEmpty()) Text("No hay albergues activos.", color = TextoSuave, fontSize = 13.sp)

    datos.albergues.forEach { a ->
        val nivel = NivelRiesgo.desdeValor(a.nivel)
        Tarjeta(Modifier.fillMaxWidth(), onClick = { onAbrir(a) }) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.albergue, color = TextoOscuro, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Pastilla(nivel.etiqueta, colorRiesgo(nivel))
                }
                a.factores?.let { f ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pastilla("Agua: ${etiquetaNivelFactor(f.calidad_agua)}", colorFactor(f.calidad_agua))
                        Pastilla("Hacin.: ${etiquetaNivelFactor(f.hacinamiento)}", colorFactor(f.hacinamiento))
                        Pastilla("Desech.: ${etiquetaNivelFactor(f.manejo_desechos)}", colorFactor(f.manejo_desechos))
                    }
                }
                val actualizado = milisDesdeIso(a.registrado_en)?.let { "Actualizado: ${hace(it).replaceFirstChar { c -> c.lowercase() }}" }
                    ?: "Sin factores registrados"
                Text(
                    actualizado + if (a.desactualizado) " · desactualizado" else "",
                    color = if (a.desactualizado) AmarilloSigep else TextoSuave, fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun DialogoAlbergue(onCancelar: () -> Unit, onGuardar: (AlbergueNuevo) -> Unit) {
    var nombre by remember { mutableStateOf("") }
    var direccion by remember { mutableStateOf("") }
    var capacidad by remember { mutableStateOf("") }
    var latitud by remember { mutableStateOf("") }
    var longitud by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    MarcoDialogo(
        titulo = "Nuevo albergue",
        error = error,
        onCancelar = onCancelar,
        onGuardar = {
            when (val r = validarAlbergueNuevo(nombre, direccion, capacidad, latitud, longitud)) {
                is ResultadoAlbergueNuevo.Invalido -> error = r.mensaje
                is ResultadoAlbergueNuevo.Valido -> onGuardar(r.cuerpo)
            }
        }
    ) {
        CampoFormulario("Nombre", nombre, { nombre = it }, obligatorio = true, placeholder = "Coliseo municipal")
        CampoFormulario("Dirección (opcional)", direccion, { direccion = it }, placeholder = "Calle 10 # 5-20")
        CampoFormulario(
            "Capacidad (personas)", capacidad, { capacidad = it },
            obligatorio = true, teclado = KeyboardType.Number
        )
        CampoFormulario(
            "Latitud (opcional)", latitud, { latitud = it },
            placeholder = "4.65"
        )
        CampoFormulario(
            "Longitud (opcional)", longitud, { longitud = it },
            placeholder = "-74.08",
            ayuda = "La ubicación permite calcular albergues cercanos."
        )
    }
}

@Composable
private fun DetalleRiesgo(
    albergue: RiesgoAlbergueDto,
    puedeRegistrar: Boolean,
    onVolver: () -> Unit,
    onAviso: (String) -> Unit
) {
    var historial by remember { mutableStateOf<List<RegistroRiesgoDto>>(emptyList()) }
    var actual by remember { mutableStateOf(albergue) }
    var error by remember { mutableStateOf<String?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var registrando by remember { mutableStateOf(false) }
    val alcance = rememberCoroutineScope()

    LaunchedEffect(albergue.albergue_id, recarga) {
        val h = RedController.historialRiesgo(albergue.albergue_id)
        if (h is ResultadoRed.Exito) historial = h.datos
        error = mensajeFalla(h)
        // El nivel y los motivos se recalculan en el servidor: se vuelve a pedir el resumen.
        val r = RedController.resumenRiesgo()
        if (r is ResultadoRed.Exito) {
            r.datos.albergues.firstOrNull { it.albergue_id == albergue.albergue_id }?.let { actual = it }
        }
    }

    TextButton(onClick = onVolver) { Text("‹ Volver a albergues", color = AzulSigep) }
    val nivel = NivelRiesgo.desdeValor(actual.nivel)
    Tarjeta(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(actual.albergue, color = TextoOscuro, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pastilla(nivel.etiqueta, colorRiesgo(nivel))
            }
            actual.puntaje?.let { Text("Puntaje de riesgo: $it de 6", color = TextoSuave, fontSize = 12.sp) }
            actual.motivos.forEach { Text("• $it", color = TextoOscuro, fontSize = 12.sp) }
        }
    }

    if (puedeRegistrar) {
        BotonPrimario("Registrar factores de riesgo", onClick = { registrando = true })
    } else {
        BannerInfo("Solo lectura: el personal de este albergue o el coordinador registran los factores.")
    }

    TituloSeccion("Historial")
    error?.let { Text(it, color = RojoSigep, fontSize = 13.sp) }
    if (historial.isEmpty() && error == null) Text("Sin registros todavía.", color = TextoSuave, fontSize = 13.sp)
    historial.forEach { r ->
        Tarjeta(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    "${formatoIso(r.registrado_en)}" + (r.registrado_por_nombre?.let { " · $it" } ?: ""),
                    color = TextoSuave, fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pastilla("Agua: ${etiquetaNivelFactor(r.calidad_agua)}", colorFactor(r.calidad_agua))
                    Pastilla("Hacin.: ${etiquetaNivelFactor(r.hacinamiento)}", colorFactor(r.hacinamiento))
                    Pastilla("Desech.: ${etiquetaNivelFactor(r.manejo_desechos)}", colorFactor(r.manejo_desechos))
                }
                r.observaciones?.takeIf { it.isNotBlank() }?.let { Text(it, color = TextoOscuro, fontSize = 12.sp) }
            }
        }
    }

    if (registrando) {
        DialogoFactores(
            onCancelar = { registrando = false },
            onGuardar = { cuerpo ->
                registrando = false
                alcance.launch {
                    when (val r = RedController.registrarFactores(albergue.albergue_id, cuerpo)) {
                        ResultadoGuardar.Exito -> { onAviso("Factores de riesgo registrados."); recarga += 1 }
                        is ResultadoGuardar.Rechazado -> onAviso(r.mensaje)
                        ResultadoGuardar.SinConexion -> onAviso("Sin conexión: no se guardó el registro.")
                    }
                }
            }
        )
    }
}

@Composable
private fun DialogoFactores(onCancelar: () -> Unit, onGuardar: (FactoresCuerpo) -> Unit) {
    var agua by remember { mutableStateOf("") }
    var hacinamiento by remember { mutableStateOf("") }
    var desechos by remember { mutableStateOf("") }
    var observaciones by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val opciones = NIVELES_FACTOR.map { etiquetaNivelFactor(it) }
    fun valor(etiqueta: String) = etiqueta.lowercase()

    MarcoDialogo(
        titulo = "Factores de riesgo",
        error = error,
        onCancelar = onCancelar,
        onGuardar = {
            if (agua.isBlank() || hacinamiento.isBlank() || desechos.isBlank()) {
                error = "Elige un nivel para los tres factores."
            } else {
                onGuardar(
                    FactoresCuerpo(
                        valor(agua), valor(hacinamiento), valor(desechos),
                        observaciones.trim().ifBlank { null }
                    )
                )
            }
        }
    ) {
        Selector("Calidad del agua", opciones, agua, { agua = it })
        Selector("Hacinamiento", opciones, hacinamiento, { hacinamiento = it })
        Selector("Manejo de desechos", opciones, desechos, { desechos = it })
        CampoFormulario("Observaciones (opcional)", observaciones, { observaciones = it }, minLineas = 2)
    }
}
