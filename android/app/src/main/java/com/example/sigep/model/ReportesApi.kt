package com.example.sigep.model

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

// DTOs de /api/reportes. Todos los campos son nulos por defecto: Gson no aplica los valores por defecto de Kotlin
// cuando falta un campo en el JSON, y una respuesta incompleta no debe tumbar la pantalla.

data class PeriodoReporteDto(
    val desde: String? = null,
    val hasta: String? = null,
    val dias: Int? = null,
    val zona_horaria: String? = null
)

data class DiaCasosDto(val dia: String? = null, val casos: Int? = null)

data class CasosReporteDto(
    val registrados: Int? = null,
    val activos: Int? = null,
    val cerrados: Int? = null,
    val nuevos_24h: Int? = null,
    val sin_evaluacion: Int? = null,
    val en_periodo: Int? = null,
    val requieren_traslado: Int? = null,
    val por_dia: List<DiaCasosDto>? = null
)

data class TriageActivosDto(
    val verde: Int? = null,
    val amarillo: Int? = null,
    val rojo: Int? = null,
    val negro: Int? = null,
    val sin_nivel: Int? = null
)

data class SindromesActivosDto(
    val febril: Int? = null,
    val gastrointestinal: Int? = null,
    val respiratorio: Int? = null,
    val trauma: Int? = null,
    val otro: Int? = null
)

data class AlertasReporteDto(val activas: AlertasActivasDto? = null, val resueltas: Int? = null)

data class ResumenReporteRespuesta(
    /** "red" (toda la red) o "albergue" (solo el albergue del usuario). */
    val alcance: String? = null,
    val periodo: PeriodoReporteDto? = null,
    val casos: CasosReporteDto? = null,
    val triage_activos: TriageActivosDto? = null,
    val sindromes_activos: SindromesActivosDto? = null,
    val alertas: AlertasReporteDto? = null
)

interface ReportesApi {
    @GET("api/reportes/resumen")
    suspend fun resumen(@Query("dias") dias: Int): Response<ResumenReporteRespuesta>

    /** `conjunto`: casos | alertas. `formato`: csv | json. El servidor responde el archivo completo. */
    @Streaming
    @GET("api/reportes/{conjunto}")
    suspend fun exportar(
        @Path("conjunto") conjunto: String,
        @Query("formato") formato: String,
        @Query("desde") desde: String? = null,
        @Query("hasta") hasta: String? = null
    ): Response<ResponseBody>
}
