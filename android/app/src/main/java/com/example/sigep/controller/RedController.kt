package com.example.sigep.controller

import com.example.sigep.model.AlbergueNuevo
import com.example.sigep.model.AlberguesCache
import com.example.sigep.model.CamaCuerpo
import com.example.sigep.model.FactoresCuerpo
import com.example.sigep.model.InventarioCuerpo
import com.example.sigep.model.IpsDetalleDto
import com.example.sigep.model.IpsResumenDto
import com.example.sigep.model.PersonalCuerpo
import com.example.sigep.model.RegistroRiesgoDto
import com.example.sigep.model.ResumenRiesgoRespuesta
import com.example.sigep.model.RetrofitClient
import org.json.JSONObject
import retrofit2.Response
import kotlin.coroutines.cancellation.CancellationException

sealed interface ResultadoRed<out T> {
    data class Exito<T>(val datos: T) : ResultadoRed<T>
    data object SinPermiso : ResultadoRed<Nothing>
    data object SinConexion : ResultadoRed<Nothing>
    data class Error(val codigo: Int) : ResultadoRed<Nothing>
}

sealed interface ResultadoGuardar {
    data object Exito : ResultadoGuardar
    data class Rechazado(val mensaje: String) : ResultadoGuardar
    data object SinConexion : ResultadoGuardar
}

/** Controlador de la red asistencial: capacidad de las IPS y riesgo de los albergues. */
object RedController {

    private suspend fun <R, T> leer(llamada: suspend () -> Response<R>, extraer: (R) -> T?): ResultadoRed<T> =
        try {
            val respuesta = llamada()
            val datos = respuesta.body()?.let(extraer)
            when {
                respuesta.isSuccessful && datos != null -> ResultadoRed.Exito(datos)
                respuesta.code() == 403 -> ResultadoRed.SinPermiso
                else -> ResultadoRed.Error(respuesta.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ResultadoRed.SinConexion
        }

    private suspend fun <R> guardar(llamada: suspend () -> Response<R>): ResultadoGuardar =
        try {
            val respuesta = llamada()
            if (respuesta.isSuccessful) {
                ResultadoGuardar.Exito
            } else {
                ResultadoGuardar.Rechazado(mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ResultadoGuardar.SinConexion
        }

    suspend fun listarIps(): ResultadoRed<List<IpsResumenDto>> =
        leer({ RetrofitClient.redApi.listarIps() }) { it.ips }

    suspend fun detalleIps(id: Long): ResultadoRed<IpsDetalleDto> =
        leer({ RetrofitClient.redApi.detalleIps(id) }) { it.ips }

    suspend fun guardarCama(ipsId: Long, cuerpo: CamaCuerpo) =
        guardar { RetrofitClient.redApi.guardarCama(ipsId, cuerpo) }

    suspend fun guardarInventario(ipsId: Long, cuerpo: InventarioCuerpo) =
        guardar { RetrofitClient.redApi.guardarInventario(ipsId, cuerpo) }

    suspend fun guardarPersonal(ipsId: Long, cuerpo: PersonalCuerpo) =
        guardar { RetrofitClient.redApi.guardarPersonal(ipsId, cuerpo) }

    /** Crea un albergue (solo coordinador). Si sale bien, lo suma a la lista de albergues del dispositivo. */
    suspend fun crearAlbergue(cuerpo: AlbergueNuevo): ResultadoGuardar =
        try {
            val respuesta = RetrofitClient.alberguesApi.crear(cuerpo)
            if (respuesta.isSuccessful) {
                respuesta.body()?.albergue?.let { creado ->
                    if (AlberguesCache.lista.none { it.id == creado.id }) AlberguesCache.lista.add(creado)
                }
                ResultadoGuardar.Exito
            } else {
                ResultadoGuardar.Rechazado(mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ResultadoGuardar.SinConexion
        }

    suspend fun resumenRiesgo(): ResultadoRed<ResumenRiesgoRespuesta> =
        leer({ RetrofitClient.redApi.resumenRiesgo() }) { it }

    suspend fun historialRiesgo(albergueId: Long): ResultadoRed<List<RegistroRiesgoDto>> =
        leer({ RetrofitClient.redApi.historialRiesgo(albergueId) }) { it.registros }

    suspend fun registrarFactores(albergueId: Long, cuerpo: FactoresCuerpo) =
        guardar { RetrofitClient.redApi.registrarFactores(albergueId, cuerpo) }

    private fun mensajeDeError(cuerpo: String?, codigo: Int): String {
        val texto = try {
            cuerpo?.let { JSONObject(it).optString("error") }
        } catch (e: Exception) {
            null
        }
        return texto?.takeIf { it.isNotBlank() } ?: "El servidor rechazó el cambio ($codigo)."
    }
}

/** Texto para el usuario cuando falla una consulta de la red. */
fun mensajeFalla(r: ResultadoRed<*>): String? = when (r) {
    is ResultadoRed.Exito -> null
    ResultadoRed.SinPermiso -> "Tu rol no tiene permiso para ver esta información."
    ResultadoRed.SinConexion -> "Sin conexión con el servidor."
    is ResultadoRed.Error -> "El servidor respondió ${r.codigo}."
}
