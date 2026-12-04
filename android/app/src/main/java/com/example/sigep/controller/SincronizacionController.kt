package com.example.sigep.controller

import android.util.Log
import com.example.sigep.model.CambioPaciente
import com.example.sigep.model.Detencion
import com.example.sigep.model.Enviador
import com.example.sigep.model.PacienteNuevo
import com.example.sigep.model.Pendiente
import com.example.sigep.model.RepositorioSigep
import com.example.sigep.model.RespuestaEnvio
import com.example.sigep.model.RetrofitClient
import com.example.sigep.model.TipoPendiente
import com.example.sigep.model.enCola
import com.example.sigep.model.mensajeDeEnvio
import com.example.sigep.model.procesarCola
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import retrofit2.Response
import kotlin.coroutines.cancellation.CancellationException

data class ResultadoEnvioCola(val enviados: Int, val rechazados: Int, val detenidoPor: Detencion?) {
    fun mensaje(manual: Boolean): String? = mensajeDeEnvio(enviados, rechazados, detenidoPor, manual)
}

/**
 * Envia lo que se guardó sin conexión (registros y evaluaciones de triage), en orden y sin duplicar:
 * cada elemento viaja con su clave (Idempotency-Key). Solo funciona con la app abierta.
 */
object SincronizacionController {

    private val cerrojo = Mutex()
    private val _enviando = MutableStateFlow(false)
    val enviando: StateFlow<Boolean> = _enviando.asStateFlow()

    /** Devuelve null si no habia nada que enviar o ya hay otro envio en curso. */
    suspend fun enviarPendientes(repo: RepositorioSigep): ResultadoEnvioCola? {
        if (enCola(repo.pendientes.toList()).isEmpty()) return null
        if (!cerrojo.tryLock()) return null
        _enviando.value = true
        try {
            val instantanea = repo.pendientes.toList()
            val conocidos = instantanea.map { it.clave }.toSet()
            val resultado = procesarCola(instantanea, EnviadorHttp(repo))
            // Lo que se registro mientras se enviaba no esta en `instantanea`: se conserva.
            val nuevos = repo.pendientes.filter { it.clave !in conocidos }
            repo.reemplazarCola(resultado.cola + nuevos)
            if (resultado.enviados > 0) CensoController.sincronizarAlbergues(repo) // cambio la ocupacion
            return ResultadoEnvioCola(resultado.enviados, resultado.rechazados, resultado.detenidoPor)
        } finally {
            _enviando.value = false
            cerrojo.unlock()
        }
    }
}

/** Traduce cada elemento de la cola a una llamada HTTP y la respuesta del servidor a un [RespuestaEnvio]. */
private class EnviadorHttp(private val repo: RepositorioSigep) : Enviador {

    override suspend fun enviar(pendiente: Pendiente): RespuestaEnvio =
        try {
            when (pendiente.tipo) {
                TipoPendiente.REGISTRO -> enviarRegistro(pendiente)
                TipoPendiente.EVALUACION -> enviarEvaluacion(pendiente)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo enviar un pendiente", e)
            RespuestaEnvio.SinConexion
        }

    private suspend fun enviarRegistro(p: Pendiente): RespuestaEnvio {
        val r = p.registro ?: return RespuestaEnvio.Rechazado("El registro guardado está incompleto.")
        val cuerpo = PacienteNuevo(
            nombres = r.nombres,
            apellidos = r.apellidos,
            tipo_sangre = r.tipoSangre,
            observaciones = r.observaciones,
            albergue_id = r.albergueId,
            tipo_documento = r.tipoDocumento,
            numero_documento = r.numeroDocumento
        )
        val respuesta = RetrofitClient.pacientesApi.crear(cuerpo, p.clave)
        val dto = respuesta.body()?.paciente
        if (respuesta.isSuccessful && dto != null) {
            repo.completarRegistro(p.clave, dto)
            return RespuestaEnvio.Enviado(dto.id)
        }
        return fallo(respuesta)
    }

    private suspend fun enviarEvaluacion(p: Pendiente): RespuestaEnvio {
        val e = p.evaluacion ?: return RespuestaEnvio.Rechazado("La evaluación guardada está incompleta.")
        val id = p.pacienteId ?: return RespuestaEnvio.Rechazado("No se encontró al paciente de esta evaluación.")
        if (e.actualizarRegistro) {
            val cambio = RetrofitClient.pacientesApi.actualizar(
                id,
                CambioPaciente(gestante = e.gestante, condiciones_previas = e.condicionesPrevias)
            )
            if (!cambio.isSuccessful) return fallo(cambio)
        }
        val respuesta = RetrofitClient.triageApi.evaluar(id, e.signos.copy(evaluado_en = e.tomadaEn), p.clave)
        val dto = respuesta.body()?.evaluacion
        if (respuesta.isSuccessful && dto != null) {
            repo.fijarEvaluacion(id, dto, e.gestante, e.condicionesPrevias)
            return RespuestaEnvio.Enviado()
        }
        return fallo(respuesta)
    }

    private fun fallo(r: Response<*>): RespuestaEnvio {
        val codigo = r.code()
        return when {
            codigo == 401 -> RespuestaEnvio.SinSesion
            codigo >= 500 -> RespuestaEnvio.ErrorServidor(codigo)
            codigo == 408 || codigo == 425 || codigo == 429 -> RespuestaEnvio.SinConexion
            else -> RespuestaEnvio.Rechazado(CensoController.mensajeDeError(r.errorBody()?.string(), codigo))
        }
    }
}
