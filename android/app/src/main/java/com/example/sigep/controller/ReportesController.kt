package com.example.sigep.controller

import android.util.Log
import com.example.sigep.model.ConjuntoReporte
import com.example.sigep.model.FormatoReporte
import com.example.sigep.model.ResumenReporteRespuesta
import com.example.sigep.model.RetrofitClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import kotlin.coroutines.cancellation.CancellationException

sealed interface ResultadoExportar {
    /** `bytes` es el archivo completo tal como lo entrega el servidor (CSV con BOM o JSON). */
    class Exito(val bytes: ByteArray) : ResultadoExportar
    data object SinPermiso : ResultadoExportar
    data object SinConexion : ResultadoExportar
    data class Falla(val mensaje: String) : ResultadoExportar
}

/** Controlador de reportes: balance de situacion y descarga de CSV / JSON desde el servidor. */
object ReportesController {

    suspend fun resumen(dias: Int): ResultadoRed<ResumenReporteRespuesta> =
        try {
            val respuesta: Response<ResumenReporteRespuesta> = RetrofitClient.reportesApi.resumen(dias)
            val cuerpo = respuesta.body()
            when {
                respuesta.isSuccessful && cuerpo != null -> ResultadoRed.Exito(cuerpo)
                respuesta.code() == 403 -> ResultadoRed.SinPermiso
                else -> ResultadoRed.Error(respuesta.code())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo consultar el resumen de reportes", e)
            ResultadoRed.SinConexion
        }

    /** Descarga el conjunto completo (el servidor limita cada archivo a 20 000 filas). */
    suspend fun exportar(conjunto: ConjuntoReporte, formato: FormatoReporte): ResultadoExportar =
        try {
            val respuesta = RetrofitClient.reportesApi.exportar(conjunto.valor, formato.valor)
            when {
                respuesta.isSuccessful -> {
                    val cuerpo = respuesta.body()
                    if (cuerpo == null) {
                        ResultadoExportar.Falla("El servidor devolvió un archivo vacío.")
                    } else {
                        // Respuesta @Streaming: se lee fuera del hilo principal.
                        ResultadoExportar.Exito(withContext(Dispatchers.IO) { cuerpo.use { it.bytes() } })
                    }
                }
                respuesta.code() == 403 -> ResultadoExportar.SinPermiso
                else -> ResultadoExportar.Falla(
                    CensoController.mensajeDeError(respuesta.errorBody()?.string(), respuesta.code())
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("SIGEP", "No se pudo descargar el reporte", e)
            ResultadoExportar.SinConexion
        }
}
