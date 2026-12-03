package com.example.sigep.model

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// Cola de envios pendientes (trabajo sin conexion). Logica pura, sin Android ni red: se prueba con JUnit.
// La app guarda lo que el personal registra aunque no haya senal y lo envia despues, en orden. Cada elemento lleva una
// `clave` unica (UUID) que viaja en la cabecera Idempotency-Key: si la respuesta se pierde y se reintenta, el servidor
// devuelve lo ya creado en lugar de duplicarlo.

enum class TipoPendiente { REGISTRO, EVALUACION }

enum class EstadoPendiente { EN_COLA, RECHAZADO }

/** Datos del paciente registrado sin conexion (lo mismo que acepta POST api/pacientes). */
data class DatosRegistro(
    val nombres: String,
    val apellidos: String,
    val tipoSangre: String? = null,
    val observaciones: String? = null,
    val albergueId: Long,
    val centro: String,
    val tipoDocumento: String? = null,
    val numeroDocumento: String? = null
)

/** Evaluacion de triage tomada sin conexion. `tomadaEn` es la hora real de los signos (ISO 8601, UTC). */
data class DatosEvaluacion(
    val signos: EvaluacionNueva,
    val gestante: Boolean,
    val condicionesPrevias: String,
    /** Si cambiaron gestante o condiciones previas, se actualiza antes el registro del paciente. */
    val actualizarRegistro: Boolean,
    val tomadaEn: String
)

data class Pendiente(
    val clave: String,
    val tipo: TipoPendiente,
    val creadoEn: Long,
    val estado: EstadoPendiente = EstadoPendiente.EN_COLA,
    val motivo: String? = null,
    val intentos: Int = 0,
    val registro: DatosRegistro? = null,
    /** Evaluacion de un paciente que ya existe en el servidor. */
    val pacienteId: Long? = null,
    /** Evaluacion de un paciente que aun esta en cola: clave de su registro. */
    val pacienteClave: String? = null,
    val evaluacion: DatosEvaluacion? = null
)

/** Resultado de intentar enviar un elemento. */
sealed interface RespuestaEnvio {
    /** Aceptado (o ya estaba guardado): `idCreado` es el id del paciente creado en un REGISTRO. */
    data class Enviado(val idCreado: Long? = null) : RespuestaEnvio
    /** El servidor lo rechaza de forma definitiva (datos invalidos, documento repetido, caso cerrado...). */
    data class Rechazado(val motivo: String) : RespuestaEnvio
    /** No hay red o el servidor no responde: se reintenta mas tarde, sin perder el orden. */
    data object SinConexion : RespuestaEnvio
    /** La sesion expiro (401): no se puede seguir hasta iniciar sesion de nuevo. */
    data object SinSesion : RespuestaEnvio
    /** El servidor fallo (5xx). Tras varios intentos se marca como rechazado para no bloquear la cola. */
    data class ErrorServidor(val codigo: Int) : RespuestaEnvio
}

fun interface Enviador {
    suspend fun enviar(pendiente: Pendiente): RespuestaEnvio
}

enum class Detencion { SIN_CONEXION, SIN_SESION }

data class ResultadoProceso(
    val cola: List<Pendiente>,
    val enviados: Int,
    val rechazados: Int,
    val detenidoPor: Detencion?
)

const val MAXIMO_ERRORES_SERVIDOR = 5

/** Codigos HTTP que justifican guardar el envio para despues en vez de avisar de un error al usuario. */
fun esReintentable(codigo: Int): Boolean = codigo == 408 || codigo == 425 || codigo == 429 || codigo >= 500

/** Id negativo y estable para mostrar un paciente que aun no existe en el servidor. */
fun idLocal(clave: String): Long = -(clave.hashCode().toLong() and 0x7fffffffL) - 1

fun esIdLocal(id: Long): Boolean = id < 0

/** AAAA-MM-DDTHH:MM:SSZ en UTC (sin java.time, que exige API 26). */
fun fechaIsoUtc(ms: Long): String {
    val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
    formato.timeZone = TimeZone.getTimeZone("UTC")
    return formato.format(java.util.Date(ms))
}

/** Resuelve las evaluaciones que esperaban a un paciente recien enviado: ahora apuntan a su id real. */
fun reenlazar(cola: List<Pendiente>, claveRegistro: String, idReal: Long): List<Pendiente> =
    cola.map {
        if (it.tipo == TipoPendiente.EVALUACION && it.pacienteId == null && it.pacienteClave == claveRegistro) {
            it.copy(pacienteId = idReal)
        } else it
    }

/** Quita un elemento; si es un registro, tambien las evaluaciones que dependian de el. */
fun descartar(cola: List<Pendiente>, clave: String): List<Pendiente> =
    cola.filterNot { it.clave == clave || (it.tipo == TipoPendiente.EVALUACION && it.pacienteClave == clave) }

fun enCola(cola: List<Pendiente>): List<Pendiente> = cola.filter { it.estado == EstadoPendiente.EN_COLA }

fun rechazados(cola: List<Pendiente>): List<Pendiente> = cola.filter { it.estado == EstadoPendiente.RECHAZADO }

/** Cuantos elementos esperan al paciente `id` (real) o a la clave de un registro en cola. */
fun evaluacionesDe(cola: List<Pendiente>, pacienteId: Long): List<Pendiente> =
    cola.filter {
        it.tipo == TipoPendiente.EVALUACION &&
            (it.pacienteId == pacienteId || (it.pacienteClave != null && idLocal(it.pacienteClave) == pacienteId))
    }

private fun plural(n: Int, uno: String, varios: String) = if (n == 1) "1 $uno" else "$n $varios"

/** "2 registros y 1 evaluación sin enviar"; vacio si no hay nada en cola. */
fun textoPendientes(cola: List<Pendiente>): String {
    val activos = enCola(cola)
    if (activos.isEmpty()) return ""
    val registros = activos.count { it.tipo == TipoPendiente.REGISTRO }
    val evaluaciones = activos.count { it.tipo == TipoPendiente.EVALUACION }
    val partes = buildList {
        if (registros > 0) add(plural(registros, "registro", "registros"))
        if (evaluaciones > 0) add(plural(evaluaciones, "evaluación", "evaluaciones"))
    }
    return partes.joinToString(" y ") + " sin enviar"
}

fun textoRechazados(cola: List<Pendiente>): String {
    val n = rechazados(cola).size
    return if (n == 0) "" else plural(n, "envío rechazado", "envíos rechazados")
}

/**
 * Envia la cola en orden de creacion. Reglas:
 *  - Sin conexion o sin sesion: se detiene y deja el resto como estaba (el orden se conserva).
 *  - Rechazo definitivo: el elemento queda marcado con su motivo y se sigue con los demas.
 *  - Una evaluacion espera a que su paciente exista; si su registro fue rechazado, se rechaza tambien.
 *  - Errores 5xx: se cuentan; al llegar a [MAXIMO_ERRORES_SERVIDOR] se rechaza para no bloquear la cola.
 */
suspend fun procesarCola(cola: List<Pendiente>, enviador: Enviador): ResultadoProceso {
    var actual = cola
    val idsNuevos = mutableMapOf<String, Long>()
    var enviados = 0
    var rechazos = 0
    var detenido: Detencion? = null

    fun reemplazar(nuevo: Pendiente) { actual = actual.map { if (it.clave == nuevo.clave) nuevo else it } }

    val orden = cola.withIndex().filter { it.value.estado == EstadoPendiente.EN_COLA }
        .sortedWith(compareBy({ it.value.creadoEn }, { it.index })).map { it.value.clave }

    for (clave in orden) {
        var p = actual.first { it.clave == clave }
        if (p.tipo == TipoPendiente.EVALUACION && p.pacienteId == null) {
            val referencia = p.pacienteClave
            val id = referencia?.let { idsNuevos[it] }
            if (id != null) {
                p = p.copy(pacienteId = id)
            } else {
                val registro = actual.firstOrNull { it.clave == referencia && it.tipo == TipoPendiente.REGISTRO }
                if (registro == null || registro.estado == EstadoPendiente.RECHAZADO) {
                    reemplazar(
                        p.copy(
                            estado = EstadoPendiente.RECHAZADO,
                            motivo = "No se envió porque el registro del paciente no se pudo enviar."
                        )
                    )
                    rechazos++
                }
                continue
            }
        }
        when (val r = enviador.enviar(p)) {
            is RespuestaEnvio.Enviado -> {
                actual = actual.filterNot { it.clave == clave }
                enviados++
                if (p.tipo == TipoPendiente.REGISTRO && r.idCreado != null) {
                    idsNuevos[clave] = r.idCreado
                    actual = reenlazar(actual, clave, r.idCreado)
                }
            }
            is RespuestaEnvio.Rechazado -> {
                reemplazar(p.copy(estado = EstadoPendiente.RECHAZADO, motivo = r.motivo, intentos = p.intentos + 1))
                rechazos++
            }
            is RespuestaEnvio.ErrorServidor -> {
                val intentos = p.intentos + 1
                if (intentos >= MAXIMO_ERRORES_SERVIDOR) {
                    reemplazar(
                        p.copy(
                            estado = EstadoPendiente.RECHAZADO,
                            intentos = intentos,
                            motivo = "El servidor no pudo procesarlo (error ${r.codigo}). Avisa al coordinador."
                        )
                    )
                    rechazos++
                } else {
                    reemplazar(p.copy(intentos = intentos))
                    detenido = Detencion.SIN_CONEXION
                    break
                }
            }
            RespuestaEnvio.SinConexion -> { detenido = Detencion.SIN_CONEXION; break }
            RespuestaEnvio.SinSesion -> { detenido = Detencion.SIN_SESION; break }
        }
    }
    return ResultadoProceso(actual, enviados, rechazos, detenido)
}

/** Aviso para el usuario tras una pasada de envio; null si no hay nada que decir (por ejemplo, cuando aun no hay senal). */
fun mensajeDeEnvio(enviados: Int, rechazados: Int, detenidoPor: Detencion?, manual: Boolean): String? {
    val plural = { n: Int -> if (n == 1) "1 pendiente" else "$n pendientes" }
    return when {
        detenidoPor == Detencion.SIN_SESION -> "Tu sesión expiró. Inicia sesión de nuevo para enviar lo pendiente."
        enviados > 0 && rechazados > 0 ->
            "Se enviaron ${plural(enviados)}. ${if (rechazados == 1) "1 fue rechazado" else "$rechazados fueron rechazados"}: revísalos."
        enviados > 0 -> "Se enviaron ${plural(enviados)}."
        rechazados > 0 -> if (rechazados == 1) "1 envío fue rechazado: revísalo." else "$rechazados envíos fueron rechazados: revísalos."
        detenidoPor == Detencion.SIN_CONEXION && manual -> "Sin conexión con el servidor. Se intentará de nuevo."
        else -> null
    }
}
