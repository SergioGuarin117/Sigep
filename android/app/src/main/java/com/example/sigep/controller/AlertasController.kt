package com.example.sigep.controller

import android.util.Log
import com.example.sigep.model.Alerta
import com.example.sigep.model.CambiarEstadoCuerpo
import com.example.sigep.model.CrearAlertaCuerpo
import com.example.sigep.model.EstadoAlerta
import com.example.sigep.model.NivelAlerta
import com.example.sigep.model.RepositorioSigep
import com.example.sigep.model.RetrofitClient
import com.example.sigep.model.aModelo
import org.json.JSONObject
import kotlin.coroutines.cancellation.CancellationException

sealed interface ResultadoDeteccion {
    data class Exito(val creadas: Int, val actualizadas: Int, val brotes: Int) : ResultadoDeteccion
    data object IaNoDisponible : ResultadoDeteccion
    data object EnCurso : ResultadoDeteccion
    data object SinPermiso : ResultadoDeteccion
    data object SinConexion : ResultadoDeteccion
    data class Falla(val mensaje: String) : ResultadoDeteccion
}

/** Controlador de alertas: lee y modifica las alertas epidemiologicas en la API y deja copia en el repositorio. */
object AlertasController {

    suspend fun sincronizar(repo: RepositorioSigep): ResultadoSync {
        return try {
            val respuesta = RetrofitClient.alertasApi.listar()
            when {
                respuesta.isSuccessful -> {
                    repo.reemplazarAlertas(respuesta.body()?.alertas.orEmpty().map { it.aModelo() })
                    ResultadoSync.EXITO
                }
                respuesta.code() == 403 -> ResultadoSync.SIN_PERMISO
                else -> ResultadoSync.ERROR
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudieron cargar las alertas", e)
            ResultadoSync.SIN_CONEXION
        }
    }

    /** Crea una alerta manual. [albergueId] null = alerta del municipio (solo coordinador y médico). */
    suspend fun crear(
        repo: RepositorioSigep,
        nivel: NivelAlerta,
        sindrome: String,
        titulo: String,
        albergueId: Long?,
        descripcion: String?
    ): ResultadoGuardar {
        return try {
            val cuerpo = CrearAlertaCuerpo(sindrome, nivel.valor, titulo.trim(), albergueId, descripcion?.trim()?.ifBlank { null })
            val respuesta = RetrofitClient.alertasApi.crear(cuerpo)
            val creada = respuesta.body()?.alerta
            if (respuesta.isSuccessful && creada != null) {
                repo.actualizarAlerta(creada.aModelo())
                ResultadoGuardar.Exito
            } else {
                ResultadoGuardar.Rechazado(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo crear la alerta", e)
            ResultadoGuardar.SinConexion
        }
    }

    suspend fun cambiarEstado(repo: RepositorioSigep, alerta: Alerta, estado: EstadoAlerta, nota: String? = null): ResultadoGuardar {
        return try {
            val respuesta = RetrofitClient.alertasApi.cambiarEstado(
                alerta.id, CambiarEstadoCuerpo(estado.valor, nota?.trim()?.ifBlank { null })
            )
            val actualizada = respuesta.body()?.alerta
            if (respuesta.isSuccessful && actualizada != null) {
                repo.actualizarAlerta(actualizada.aModelo())
                ResultadoGuardar.Exito
            } else {
                ResultadoGuardar.Rechazado(CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo cambiar el estado de la alerta", e)
            ResultadoGuardar.SinConexion
        }
    }

    /** Pide al servidor una pasada de deteccion de brotes (solo coordinador) y refresca la lista. */
    suspend fun detectar(repo: RepositorioSigep): ResultadoDeteccion {
        return try {
            val respuesta = RetrofitClient.alertasApi.detectar()
            when {
                respuesta.isSuccessful -> {
                    val r = respuesta.body()
                    sincronizar(repo)
                    ResultadoDeteccion.Exito(r?.creadas ?: 0, r?.actualizadas ?: 0, r?.brotes_detectados ?: 0)
                }
                respuesta.code() == 403 -> ResultadoDeteccion.SinPermiso
                respuesta.code() == 409 -> ResultadoDeteccion.EnCurso
                respuesta.code() == 503 -> ResultadoDeteccion.IaNoDisponible
                else -> ResultadoDeteccion.Falla(
                    mensajeDe(respuesta.errorBody()?.string(), respuesta.code())
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo ejecutar la detección de brotes", e)
            ResultadoDeteccion.SinConexion
        }
    }

    private fun mensajeDe(cuerpo: String?, codigo: Int): String = try {
        cuerpo?.let { JSONObject(it).optString("error") }?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        null
    } ?: "El servidor respondió $codigo."
}
