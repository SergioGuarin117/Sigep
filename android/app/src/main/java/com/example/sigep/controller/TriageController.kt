package com.example.sigep.controller

import android.util.Log
import com.example.sigep.model.CambioPaciente
import com.example.sigep.model.ConfirmarTriage
import com.example.sigep.model.DatosEvaluacion
import com.example.sigep.model.EvaluacionDto
import com.example.sigep.model.EvaluacionNueva
import com.example.sigep.model.Paciente
import com.example.sigep.model.Pendiente
import com.example.sigep.model.RepositorioSigep
import com.example.sigep.model.RetrofitClient
import com.example.sigep.model.Triage
import com.example.sigep.model.TipoPendiente
import com.example.sigep.model.esIdLocal
import com.example.sigep.model.esReintentable
import com.example.sigep.model.fechaIsoUtc
import com.example.sigep.model.idLocal
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

sealed interface ResultadoTriage {
    data class Exito(val evaluacion: EvaluacionDto) : ResultadoTriage
    /** Sin conexion: la evaluacion quedo guardada en el telefono; el nivel se calcula al enviarla. */
    data object EnCola : ResultadoTriage
    data class Falla(val mensaje: String) : ResultadoTriage
}

sealed interface ResultadoHistorial {
    data class Exito(val evaluaciones: List<EvaluacionDto>) : ResultadoHistorial
    data class Falla(val mensaje: String) : ResultadoHistorial
}

/** Controlador del triage: registra evaluaciones, consulta el historial y confirma el nivel (médico). */
object TriageController {

    /**
     * Guarda la evaluación en el servidor, que calcula el nivel sugerido.
     * Si cambiaron los datos del registro que usan las reglas (gestante, condiciones previas) se actualizan antes.
     * Sin conexión (o con el servidor caído) la evaluación se guarda en el teléfono con la hora real de los signos y
     * se envía sola después; el nivel lo calcula el servidor al recibirla, no el teléfono.
     */
    suspend fun evaluar(
        repo: RepositorioSigep,
        paciente: Paciente,
        evaluacion: EvaluacionNueva,
        gestante: Boolean,
        condicionesPrevias: String
    ): ResultadoTriage {
        val previas = condicionesPrevias.trim().take(2000)
        val cambioRegistro = gestante != paciente.gestante || previas != paciente.condicionesPrevias
        val clave = UUID.randomUUID().toString()
        val tomadaEn = fechaIsoUtc(System.currentTimeMillis())

        fun aCola(): ResultadoTriage {
            val local = esIdLocal(paciente.id)
            // Un paciente registrado sin conexion todavia no tiene id real: la evaluacion espera a su registro.
            val registro = if (local) repo.pendientes.firstOrNull {
                it.tipo == TipoPendiente.REGISTRO && idLocal(it.clave) == paciente.id
            } else null
            if (local && registro == null) {
                return ResultadoTriage.Falla("Este paciente ya no está en la cola de envíos. Vuelve a registrarlo.")
            }
            repo.encolar(
                Pendiente(
                    clave = clave,
                    tipo = TipoPendiente.EVALUACION,
                    creadoEn = System.currentTimeMillis(),
                    pacienteId = if (local) null else paciente.id,
                    pacienteClave = registro?.clave,
                    evaluacion = DatosEvaluacion(
                        signos = evaluacion.copy(evaluado_en = tomadaEn),
                        gestante = gestante,
                        condicionesPrevias = previas,
                        actualizarRegistro = cambioRegistro,
                        tomadaEn = tomadaEn
                    )
                )
            )
            if (cambioRegistro) repo.fijarDatosClinicos(paciente.id, gestante, previas)
            return ResultadoTriage.EnCola
        }

        if (esIdLocal(paciente.id)) return aCola()
        return try {
            if (cambioRegistro) {
                val r = RetrofitClient.pacientesApi.actualizar(
                    paciente.id,
                    CambioPaciente(gestante = gestante, condiciones_previas = previas)
                )
                if (esReintentable(r.code())) return aCola()
                if (!r.isSuccessful) {
                    return ResultadoTriage.Falla(CensoController.mensajeDeError(r.errorBody()?.string(), r.code()))
                }
            }
            val respuesta = RetrofitClient.triageApi.evaluar(paciente.id, evaluacion, clave)
            val dto = respuesta.body()?.evaluacion
            when {
                respuesta.isSuccessful && dto != null -> {
                    repo.fijarEvaluacion(paciente.id, dto, gestante, previas)
                    ResultadoTriage.Exito(dto)
                }
                esReintentable(respuesta.code()) -> aCola()
                else -> ResultadoTriage.Falla(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "Sin conexión: la evaluación queda en la cola de envíos", e)
            aCola()
        }
    }

    suspend fun historial(pacienteId: Long): ResultadoHistorial {
        if (esIdLocal(pacienteId)) return ResultadoHistorial.Exito(emptyList()) // aun no existe en el servidor
        return try {
            val respuesta = RetrofitClient.triageApi.historial(pacienteId)
            val cuerpo = respuesta.body()
            if (respuesta.isSuccessful && cuerpo != null) {
                ResultadoHistorial.Exito(cuerpo.evaluaciones)
            } else {
                ResultadoHistorial.Falla(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo cargar el historial de triage", e)
            ResultadoHistorial.Falla("Sin conexión con el servidor.")
        }
    }

    /** Solo el médico de triage puede confirmar; el servidor lo valida. */
    suspend fun confirmar(
        repo: RepositorioSigep,
        pacienteId: Long,
        evaluacionId: Long,
        nivel: Triage
    ): ResultadoTriage {
        if (esIdLocal(pacienteId)) return ResultadoTriage.Falla("Este paciente aún no se envió al servidor.")
        return try {
            val respuesta = RetrofitClient.triageApi.confirmar(evaluacionId, ConfirmarTriage(nivel.valor))
            val dto = respuesta.body()?.evaluacion
            if (respuesta.isSuccessful && dto != null) {
                repo.fijarEvaluacion(pacienteId, dto)
                ResultadoTriage.Exito(dto)
            } else {
                ResultadoTriage.Falla(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo confirmar el nivel", e)
            ResultadoTriage.Falla("Sin conexión con el servidor. No se confirmó el nivel.")
        }
    }
}
