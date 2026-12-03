package com.example.sigep.view

import androidx.compose.ui.unit.dp
import com.example.sigep.model.*
import com.example.sigep.controller.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PantallaPrincipal(
    nombreUsuario: String,
    rol: Rol,
    miId: Long,
    albergueId: Long?,
    ipsId: Long?,
    onCerrarSesion: () -> Unit
) {
    val contexto = LocalContext.current
    val repo = remember { RepositorioSigep(contexto.applicationContext, miId) }
    val borrador = remember { BorradorPaciente() }

    val visibles = remember(rol) { Pestana.paraRol(rol) }
    var pestana by rememberSaveable { mutableStateOf(Pestana.INICIO) }
    // Si el rol cambia (lo ajusta el coordinador) y la pestaña ya no esta permitida, se vuelve al inicio.
    LaunchedEffect(visibles) {
        if (pestana !in visibles) pestana = Pestana.INICIO
    }
    var ruta by remember { mutableStateOf<RutaCasos>(RutaCasos.Lista) }
    // Roles con la barra llena (5 pestañas) abren la Red desde Inicio, como una sub-pantalla.
    var redAbierta by rememberSaveable { mutableStateOf(false) }
    // La matriz de recursos (demanda vs. capacidad) tambien se abre desde Inicio.
    var matrizAbierta by rememberSaveable { mutableStateOf(false) }
    var vistaCasos by rememberSaveable { mutableIntStateOf(0) }
    var mensaje by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mensaje) {
        if (mensaje != null) {
            delay(4000)
            mensaje = null
        }
    }

    // ---- Envios guardados sin conexion: salen solos al abrir la app, al volver la senal y cada 30 s mientras haya cola.
    val alcanceEnvio = rememberCoroutineScope()
    val enviando by SincronizacionController.enviando.collectAsState()
    var verPendientes by remember { mutableStateOf(false) }
    var confirmarSalida by remember { mutableStateOf(false) }
    val hayEnCola = repo.pendientes.any { it.estado == EstadoPendiente.EN_COLA }

    fun enviarPendientes(manual: Boolean) {
        alcanceEnvio.launch {
            val r = SincronizacionController.enviarPendientes(repo)
            if (r == null) {
                if (manual && !hayEnCola) mensaje = "No hay envíos pendientes."
            } else {
                r.mensaje(manual)?.let { mensaje = it }
            }
        }
    }
    AlRecuperarRed { enviarPendientes(manual = false) }
    LaunchedEffect(hayEnCola) {
        while (hayEnCola) {
            delay(30_000)
            enviarPendientes(manual = false)
        }
    }

    // Albergues y censo vienen de la API: se refrescan al abrir la app y al volver a Inicio o Casos.
    // El director de IPS no ve datos individuales de pacientes, asi que para el no se piden.
    LaunchedEffect(pestana) {
        if (pestana == Pestana.INICIO || pestana == Pestana.CASOS) {
            val resultado = CensoController.sincronizar(repo, conPacientes = rol != Rol.DIRECTOR_IPS)
            if (resultado == ResultadoSync.SIN_CONEXION) {
                mensaje = "Sin conexión con el servidor: se muestran los últimos datos guardados."
            }
        }
        // Las alertas alimentan la campana, Inicio y Reportes; la pestaña Alertas las refresca por su cuenta.
        if (pestana == Pestana.INICIO || pestana == Pestana.REPORTES) {
            AlertasController.sincronizar(repo)
        }
    }

    fun irARegistro() {
        pestana = Pestana.CASOS
        vistaCasos = 0
        ruta = RutaCasos.Registro
    }

    fun abrirPaciente(id: Long) {
        pestana = Pestana.CASOS
        ruta = RutaCasos.Detalle(id)
    }

    fun volverCasos() {
        when (val actual = ruta) {
            is RutaCasos.Registro -> {
                if (borrador.paso > 1) {
                    borrador.paso -= 1
                } else {
                    borrador.limpiar()
                    ruta = RutaCasos.Lista
                }
            }
            is RutaCasos.Condicion -> {
                if (actual.esNuevo) {
                    repo.pacientePorId(actual.pacienteId)?.let {
                        mensaje = "${it.nombreCompleto} quedó registrado. La condición está pendiente."
                    }
                    ruta = RutaCasos.Lista
                } else {
                    ruta = RutaCasos.Detalle(actual.pacienteId)
                }
            }
            is RutaCasos.Detalle -> ruta = RutaCasos.Lista
            is RutaCasos.Lista -> Unit
        }
    }

    BackHandler(enabled = pestana == Pestana.CASOS && ruta !is RutaCasos.Lista) { volverCasos() }

    val enSubPantalla = (pestana == Pestana.CASOS && ruta !is RutaCasos.Lista) ||
        (pestana == Pestana.INICIO && (redAbierta || matrizAbierta))
    val titulo = if (pestana == Pestana.INICIO && matrizAbierta) {
        "Matriz de recursos"
    } else if (pestana == Pestana.INICIO && redAbierta) {
        "Red asistencial"
    } else if (pestana == Pestana.CASOS) {
        when (ruta) {
            is RutaCasos.Lista -> "Casos"
            is RutaCasos.Registro -> "Registro"
            is RutaCasos.Condicion -> "Condición"
            is RutaCasos.Detalle -> "Paciente"
        }
    } else {
        pestana.etiqueta
    }

    val tecladoVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val alertasActivas = repo.alertas.count { it.estado != EstadoAlerta.RESUELTA }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = FondoApp,
        topBar = {
            Column {
            Encabezado(
                titulo = titulo,
                alertasActivas = alertasActivas,
                rolEtiqueta = rol.etiqueta,
                onAtras = if (enSubPantalla) ({
                    if (pestana == Pestana.INICIO && (redAbierta || matrizAbierta)) {
                        redAbierta = false
                        matrizAbierta = false
                    } else volverCasos()
                }) else null,
                onCampana = { pestana = Pestana.ALERTAS },
                onCerrarSesion = { if (repo.pendientes.isNotEmpty()) confirmarSalida = true else onCerrarSesion() }
            )
            BarraPendientes(repo, enviando, onEnviar = { enviarPendientes(manual = true) }, onVer = { verPendientes = true })
            }
        },
        bottomBar = {
            if (!tecladoVisible) {
                NavigationBar(containerColor = Color.White) {
                    visibles.forEach { p ->
                        NavigationBarItem(
                            selected = pestana == p,
                            onClick = {
                                if (pestana == p && p == Pestana.CASOS) ruta = RutaCasos.Lista
                                redAbierta = false
                                matrizAbierta = false
                                pestana = p
                            },
                            icon = { Icon(p.icono, contentDescription = p.etiqueta) },
                            label = { Text(p.etiqueta, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = AzulSigep,
                                selectedTextColor = AzulSigep,
                                indicatorColor = AzulClaro,
                                unselectedIconColor = TextoSuave,
                                unselectedTextColor = TextoSuave
                            )
                        )
                    }
                }
            }
        }
    ) { espacio ->
        Box(Modifier.padding(espacio).fillMaxSize()) {
            when (pestana) {
                Pestana.INICIO -> if (matrizAbierta) {
                    ContenidoMatriz(rol, onSalir = { matrizAbierta = false }, onMensaje = { mensaje = it })
                } else if (redAbierta) {
                    ContenidoRed(rol, albergueId, ipsId, onSalir = { redAbierta = false })
                } else ContenidoInicio(
                    repo = repo,
                    rol = rol,
                    nombreUsuario = nombreUsuario,
                    visibles = visibles,
                    onIrA = { destino ->
                        if (destino == Pestana.CASOS) ruta = RutaCasos.Lista
                        if (destino == Pestana.RED && Pestana.RED !in visibles) {
                            redAbierta = true
                        } else {
                            pestana = destino
                        }
                    },
                    onRegistrar = { irARegistro() },
                    onAbrirPaciente = { abrirPaciente(it) },
                    onAbrirMatriz = { matrizAbierta = true }
                )

                Pestana.ALERTAS -> ContenidoAlertas(repo, rol, albergueId, onMensaje = { mensaje = it })

                Pestana.CASOS -> PantallaCasos(
                    repo = repo,
                    rol = rol,
                    ruta = ruta,
                    onRuta = { ruta = it },
                    borrador = borrador,
                    vista = vistaCasos,
                    onVista = { vistaCasos = it },
                    mensaje = mensaje,
                    onMensaje = { mensaje = it }
                )

                Pestana.RED -> ContenidoRed(rol, albergueId, ipsId)

                Pestana.EQUIPOS -> ContenidoEquipos(repo)

                Pestana.REPORTES -> ContenidoReportes(repo, rol, onMensaje = { mensaje = it })

                Pestana.USUARIOS -> ContenidoUsuarios(miId)
            }

            // Aviso global (Alertas, Matriz, Inicio...). Casos pinta el suyo dentro de su pantalla.
            val aviso = mensaje
            if (aviso != null && pestana != Pestana.CASOS) {
                Box(
                    Modifier
                        .align(androidx.compose.ui.Alignment.BottomCenter)
                        .padding(12.dp)
                ) { BannerInfo(aviso) }
            }
        }
    }

    if (verPendientes) {
        DialogoPendientes(repo, enviando, onEnviar = { enviarPendientes(manual = true) }, onCerrar = { verPendientes = false })
    }
    if (confirmarSalida) {
        DialogoSalirConPendientes(
            repo = repo,
            enviando = enviando,
            onEnviar = { enviarPendientes(manual = true) },
            onSalirYBorrar = {
                confirmarSalida = false
                RepositorioSigep.borrarCola(contexto.applicationContext, miId)
                onCerrarSesion()
            },
            onCancelar = { confirmarSalida = false }
        )
    }
}
