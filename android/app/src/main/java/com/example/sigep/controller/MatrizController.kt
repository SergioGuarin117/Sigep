package com.example.sigep.controller

import android.util.Log
import com.example.sigep.model.DecisionCuerpo
import com.example.sigep.model.EstadoRecomendacion
import com.example.sigep.model.ListaRecomendacionesRespuesta
import com.example.sigep.model.MatrizRespuesta
import com.example.sigep.model.RetrofitClient
import com.example.sigep.model.SinCubrirDto
import retrofit2.Response
import kotlin.coroutines.cancellation.CancellationException

sealed interface ResultadoGenerar {
    data class Exito(val generadas: Int, val sinCubrir: List<SinCubrirDto>) : ResultadoGenerar
    data object IaNoDisponible : ResultadoGenerar
    data object EnCurso : ResultadoGenerar
    data object SinPermiso : ResultadoGenerar
    data object SinConexion : ResultadoGenerar
    data class Falla(val mensaje: String) : ResultadoGenerar
}

/** Controlador de la matriz demanda vs. capacidad y de las recomendaciones de recursos. */
object MatrizController {

    private suspend fun <R> leer(llamada: suspend () -> Response<R>): ResultadoRed<R> =
        try {
            val respuesta = llamada()
            val cuerpo = respuesta.body()
            when {
                respuesta.isSuccessful && cuerpo != null -> ResultadoRed.Exito(cuerpo)
                respuesta.code() == 403 -> ResultadoRed.SinPermiso
                else -> ResultadoRed.Error(respuesta.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo consultar la matriz de recursos", e)
            ResultadoRed.SinConexion
        }

    suspend fun matriz(): ResultadoRed<MatrizRespuesta> = leer { RetrofitClient.matrizApi.matriz() }

    suspend fun recomendaciones(): ResultadoRed<ListaRecomendacionesRespuesta> =
        leer { RetrofitClient.matrizApi.recomendaciones() }

    /** Pide al servidor (y este a la IA) que reparta los excedentes hacia los faltantes. */
    suspend fun generar(): ResultadoGenerar =
        try {
            val respuesta = RetrofitClient.matrizApi.generar()
            when {
                respuesta.isSuccessful -> {
                    val cuerpo = respuesta.body()
                    ResultadoGenerar.Exito(cuerpo?.generadas ?: 0, cuerpo?.sin_cubrir.orEmpty())
                }
                respuesta.code() == 503 -> ResultadoGenerar.IaNoDisponible
                respuesta.code() == 409 -> ResultadoGenerar.EnCurso
                respuesta.code() == 403 -> ResultadoGenerar.SinPermiso
                else -> ResultadoGenerar.Falla(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudieron generar las recomendaciones", e)
            ResultadoGenerar.SinConexion
        }

    /** Aprueba, rechaza o marca como ejecutada una recomendacion (solo el coordinador). */
    suspend fun decidir(id: Long, estado: EstadoRecomendacion): ResultadoGuardar =
        try {
            val respuesta = RetrofitClient.matrizApi.decidir(id, DecisionCuerpo(estado.valor))
            if (respuesta.isSuccessful) {
                ResultadoGuardar.Exito
            } else {
                ResultadoGuardar.Rechazado(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo actualizar la recomendacion", e)
            ResultadoGuardar.SinConexion
        }
}
