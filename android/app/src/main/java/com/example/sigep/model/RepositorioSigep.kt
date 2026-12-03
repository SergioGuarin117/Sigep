package com.example.sigep.model

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Guarda los datos de la operación en el dispositivo (SharedPreferences + JSON).
 * Las listas son "state lists" de Compose: cualquier cambio redibuja la pantalla.
 */
class RepositorioSigep(contexto: Context, usuarioId: Long = 0L) {

    private val prefs = contexto.getSharedPreferences("sigep_datos", Context.MODE_PRIVATE)
    // La cola de envios pendientes va aparte y por usuario: cerrar la sesion por expiracion NO la borra.
    private val prefsCola = contexto.getSharedPreferences(ARCHIVO_COLA, Context.MODE_PRIVATE)
    private val claveCola = "cola_$usuarioId"
    private val gson = Gson()

    val pacientes = mutableStateListOf<Paciente>()
    val alertas = mutableStateListOf<Alerta>()
    val equipos = mutableStateListOf<Equipo>()

    /** Registros y evaluaciones hechos sin conexion que aun no llegaron al servidor (ver ColaPendientes). */
    val pendientes = mutableStateListOf<Pendiente>()

    init {
        AlberguesCache.lista.clear()
        AlberguesCache.lista.addAll(leer("albergues", object : TypeToken<List<AlbergueDto>>() {}))
        pacientes.addAll(leer("pacientes_v2", object : TypeToken<List<Paciente>>() {}))
        alertas.addAll(leer("alertas_api", object : TypeToken<List<Alerta>>() {}))
        // Las alertas de ejemplo guardadas por versiones anteriores ya no se usan: ahora vienen de la API.
        if (prefs.contains("alertas")) prefs.edit().remove("alertas").apply()
        equipos.addAll(leer("equipos", object : TypeToken<List<Equipo>>() {}))
        pendientes.addAll(leerCola())
        reconstruirLocales()

        if (!prefs.contains("equipos")) {
            equipos.addAll(equiposIniciales())
            guardarEquipos()
        }
    }

    companion object {
        private const val ARCHIVO_COLA = "sigep_cola"

        /** Borra la cola de envios pendientes de ese usuario (solo cuando el decide cerrar sesion sin enviarlos). */
        fun borrarCola(contexto: Context?, usuarioId: Long) {
            contexto?.getSharedPreferences(ARCHIVO_COLA, Context.MODE_PRIVATE)
                ?.edit()?.remove("cola_$usuarioId")?.apply()
        }

        /** Quita del dispositivo los datos de pacientes (se usa al cerrar sesión). */
        fun borrarDatosPersonales(contexto: Context?) {
            contexto?.getSharedPreferences("sigep_datos", Context.MODE_PRIVATE)
                ?.edit()?.remove("pacientes_v2")?.remove("pacientes")?.apply()
        }
    }

    // ---------- Albergues (vienen de la API) ----------

    fun reemplazarAlbergues(nuevos: List<AlbergueDto>) {
        AlberguesCache.lista.clear()
        AlberguesCache.lista.addAll(nuevos)
        prefs.edit().putString("albergues", gson.toJson(nuevos)).apply()
    }

    // ---------- Pacientes ----------

    /** Reemplaza la lista por la del servidor (que incluye el resumen de triage de cada paciente). */
    fun reemplazarPacientes(remotos: List<PacienteDto>) {
        val previos = pacientes.associateBy { it.id }
        val locales = pacientes.filter { esIdLocal(it.id) } // aun no estan en el servidor: no se pierden
        val nuevos = remotos.map { aPaciente(it, previos[it.id]) }
        pacientes.clear()
        pacientes.addAll(locales)
        pacientes.addAll(nuevos)
        guardarPacientes()
    }

    /** Agrega un paciente recien registrado en el servidor (aun sin evaluacion de triage). */
    fun agregarDesdeServidor(dto: PacienteDto): Paciente {
        val paciente = aPaciente(dto, null)
        pacientes.removeAll { it.id == paciente.id }
        pacientes.add(0, paciente)
        guardarPacientes()
        return paciente
    }

    fun fijarCierre(id: Long, cerrado: Boolean) = actualizarPaciente(id) { it.copy(cerrado = cerrado) }

    private fun aPaciente(dto: PacienteDto, previo: Paciente?): Paciente = Paciente(
        id = dto.id,
        numero = dto.codigo?.substringAfter("P-")?.toIntOrNull() ?: previo?.numero ?: 0,
        nombre = dto.nombres,
        apellido = dto.apellidos,
        tipoSangre = dto.tipo_sangre ?: "Desconocido",
        centro = AlberguesCache.porId(dto.albergue_id)?.nombre ?: "Sin albergue",
        observaciones = dto.observaciones.orEmpty(),
        creadoEn = milisDesdeIso(dto.creado_en) ?: previo?.creadoEn ?: System.currentTimeMillis(),
        cerrado = dto.cerrado,
        gestante = dto.gestante,
        condicionesPrevias = dto.condiciones_previas.orEmpty(),
        triage = dto.triage?.let { aResumen(it) }
    )

    private fun aResumen(t: TriageResumenDto): ResumenTriage? {
        val sugerido = Triage.desdeValor(t.nivel_sugerido) ?: return null
        return ResumenTriage(
            evaluacionId = t.evaluacion_id,
            sugerido = sugerido,
            confirmado = Triage.desdeValor(t.nivel_final),
            sindrome = Sindrome.desdeValor(t.sindrome),
            estado = EstadoClinico.desdeValor(t.estado_clinico),
            requiereTraslado = t.requiere_traslado,
            evaluadoEn = milisDesdeIso(t.evaluado_en) ?: System.currentTimeMillis()
        )
    }

    /** Guarda el resultado de una evaluacion o confirmacion hecha en el servidor. */
    fun fijarEvaluacion(id: Long, e: EvaluacionDto, gestante: Boolean? = null, previas: String? = null) =
        actualizarPaciente(id) { p ->
            val sugerido = Triage.desdeValor(e.sugerencia.nivel)
            p.copy(
                gestante = gestante ?: p.gestante,
                condicionesPrevias = previas ?: p.condicionesPrevias,
                triage = if (sugerido == null || !esLaMasReciente(p, e)) p.triage else ResumenTriage(
                    evaluacionId = e.id,
                    sugerido = sugerido,
                    confirmado = Triage.desdeValor(e.decision?.nivel_final),
                    sindrome = Sindrome.desdeValor(e.sindrome),
                    estado = EstadoClinico.desdeValor(e.estado_clinico),
                    requiereTraslado = e.requiere_traslado,
                    evaluadoEn = milisDesdeIso(e.evaluado_en) ?: System.currentTimeMillis()
                )
            )
        }

    /** Una evaluacion enviada con retraso (sin conexion) no debe tapar a otra mas reciente que ya esta guardada. */
    private fun esLaMasReciente(p: Paciente, e: EvaluacionDto): Boolean {
        val actual = p.triage ?: return true
        if (actual.evaluacionId == e.id) return true
        return (milisDesdeIso(e.evaluado_en) ?: System.currentTimeMillis()) >= actual.evaluadoEn
    }

    /** Actualiza gestante / condiciones previas de un paciente (por ejemplo, el de una evaluacion en cola). */
    fun fijarDatosClinicos(id: Long, gestante: Boolean, previas: String) =
        actualizarPaciente(id) { it.copy(gestante = gestante, condicionesPrevias = previas) }

    fun pacientePorId(id: Long): Paciente? = pacientes.firstOrNull { it.id == id }

    private fun actualizarPaciente(id: Long, cambio: (Paciente) -> Paciente) {
        val i = pacientes.indexOfFirst { it.id == id }
        if (i >= 0) {
            pacientes[i] = cambio(pacientes[i])
            guardarPacientes()
        }
    }

    // ---------- Alertas (vienen de la API) ----------

    fun reemplazarAlertas(nuevas: List<Alerta>) {
        alertas.clear()
        alertas.addAll(nuevas)
        guardarAlertas()
    }

    /** Actualiza una alerta que cambio en el servidor (por ejemplo, su estado); si no estaba, la agrega. */
    fun actualizarAlerta(alerta: Alerta) {
        val i = alertas.indexOfFirst { it.id == alerta.id }
        if (i >= 0) alertas[i] = alerta else alertas.add(0, alerta)
        guardarAlertas()
    }

    // ---------- Cola de envios pendientes (sin conexion) ----------

    private fun pacienteLocal(p: Pendiente): Paciente {
        val r = p.registro!!
        return Paciente(
            id = idLocal(p.clave),
            numero = 0,
            nombre = r.nombres,
            apellido = r.apellidos,
            tipoSangre = r.tipoSangre ?: "Desconocido",
            centro = r.centro,
            observaciones = r.observaciones.orEmpty(),
            creadoEn = p.creadoEn,
            sinEnviar = true
        )
    }

    /** Los pacientes registrados sin conexion se muestran en las listas con un id negativo hasta que se envien. */
    private fun reconstruirLocales() {
        pacientes.removeAll { esIdLocal(it.id) }
        val previos = pendientes.filter { it.tipo == TipoPendiente.REGISTRO && it.registro != null }
        pacientes.addAll(0, previos.sortedByDescending { it.creadoEn }.map { pacienteLocal(it) })
    }

    /** Guarda un envio para cuando haya conexion. Si es un registro, el paciente aparece ya en las listas. */
    fun encolar(p: Pendiente) {
        pendientes.add(p)
        guardarCola()
        if (p.tipo == TipoPendiente.REGISTRO && p.registro != null) {
            pacientes.removeAll { it.id == idLocal(p.clave) }
            pacientes.add(0, pacienteLocal(p))
        }
    }

    fun reemplazarCola(nueva: List<Pendiente>) {
        pendientes.clear()
        pendientes.addAll(nueva)
        guardarCola()
        reconstruirLocales()
    }

    fun descartarPendiente(clave: String) = reemplazarCola(descartar(pendientes.toList(), clave))

    /** El servidor ya tiene el registro: el paciente local se cambia por el real. */
    fun completarRegistro(clave: String, dto: PacienteDto): Paciente {
        pacientes.removeAll { it.id == idLocal(clave) }
        return agregarDesdeServidor(dto)
    }

    private fun leerCola(): List<Pendiente> {
        val json = prefsCola.getString(claveCola, null) ?: return emptyList()
        return try {
            gson.fromJson<List<Pendiente>>(json, object : TypeToken<List<Pendiente>>() {}.type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun guardarCola() = prefsCola.edit().putString(claveCola, gson.toJson(pendientes.toList())).apply()

    // ---------- Equipos ----------

    fun actualizarEquipo(codigo: String, estado: EstadoEquipo, albergue: String) {
        val i = equipos.indexOfFirst { it.codigo == codigo }
        if (i >= 0) {
            equipos[i] = equipos[i].copy(estado = estado, albergue = albergue)
            guardarEquipos()
        }
    }

    // ---------- Persistencia ----------

    private fun <T> leer(clave: String, tipo: TypeToken<List<T>>): List<T> {
        val json = prefs.getString(clave, null) ?: return emptyList()
        return try {
            gson.fromJson<List<T>>(json, tipo.type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    // Los pacientes sin enviar viven en la cola, no en esta lista persistida.
    private fun guardarPacientes() =
        prefs.edit().putString("pacientes_v2", gson.toJson(pacientes.filter { !esIdLocal(it.id) })).apply()

    private fun guardarAlertas() =
        prefs.edit().putString("alertas_api", gson.toJson(alertas.toList())).apply()

    private fun guardarEquipos() =
        prefs.edit().putString("equipos", gson.toJson(equipos.toList())).apply()

    // ---------- Datos de arranque (equipos del operativo) ----------

    private fun equiposIniciales(): List<Equipo> = listOf(
        Equipo("E-01", "Vigilancia epidemiológica", 3, "El Pinar", EstadoEquipo.EN_CAMPO),
        Equipo("E-02", "Vigilancia epidemiológica", 3, "Las Flores", EstadoEquipo.EN_CAMPO),
        Equipo("E-03", "Saneamiento y agua segura", 4, "La Rivera", EstadoEquipo.EN_CAMPO),
        Equipo("E-04", "Saneamiento y agua segura", 3, "El Puente", EstadoEquipo.EN_CAMPO),
        Equipo("E-05", "Atención sanitaria", 4, "La Rivera", EstadoEquipo.EN_CAMPO),
        Equipo("E-06", "Atención sanitaria", 3, "Las Flores", EstadoEquipo.EN_CAMPO),
        Equipo("E-07", "Reserva operativa", 3, BASE_MUNICIPAL, EstadoEquipo.DISPONIBLE),
        Equipo("E-08", "Reserva operativa", 3, BASE_MUNICIPAL, EstadoEquipo.DISPONIBLE)
    )
}

/** Convierte una fecha ISO del servidor (UTC) a milisegundos; null si no se puede leer. */
fun milisDesdeIso(texto: String?): Long? {
    if (texto == null || texto.length < 19) return null
    return try {
        val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        formato.timeZone = TimeZone.getTimeZone("UTC")
        formato.parse(texto.substring(0, 19))?.time
    } catch (e: Exception) {
        null
    }
}
