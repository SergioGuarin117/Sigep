package com.example.sigep.model

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

// Respuestas de api/alertas. Casi todo es opcional: Gson no aplica los valores por defecto si el campo falta.

data class EntradaHistorialDto(
    val estado: String? = null,
    val anterior: String? = null,
    val por: Long? = null,
    val en: String? = null,
    val nota: String? = null
)

/** Parte `detalle` de una alerta: motivos de la IA, descripcion manual e historial de estados. */
data class DetalleAlertaDto(
    val motivos: List<String>? = null,
    val avisos: List<String>? = null,
    val descripcion: String? = null,
    val historial: List<EntradaHistorialDto>? = null,
    val vecinos_afectados: List<Long>? = null,
    val tasa_ataque: Double? = null
)

data class AlertaDto(
    val id: Long,
    val albergue_id: Long? = null,
    val albergue: String? = null,
    val sindrome: String? = null,
    val nivel: String? = null,
    val estado: String? = null,
    val titulo: String? = null,
    val casos_detectados: Int? = null,
    val riesgo_ia: Double? = null,
    val origen: String? = null,
    val detalle: DetalleAlertaDto? = null,
    val creada_en: String? = null,
    val actualizado_en: String? = null
)

data class ListaAlertasRespuesta(
    val total: Int = 0,
    val alertas: List<AlertaDto>? = null
)

data class DetalleAlertaRespuesta(val alerta: AlertaDto? = null)

/** Cuerpo de POST api/alertas (alerta manual). */
data class CrearAlertaCuerpo(
    val sindrome: String,
    val nivel: String,
    val titulo: String,
    val albergue_id: Long? = null,
    val descripcion: String? = null
)

/** Cuerpo de PATCH api/alertas/{id}/estado. */
data class CambiarEstadoCuerpo(val estado: String, val nota: String? = null)

/** Resultado de POST api/alertas/detectar. */
data class DeteccionRespuesta(
    val brotes_detectados: Int? = null,
    val creadas: Int? = null,
    val actualizadas: Int? = null,
    val omitidas: Int? = null
)

interface AlertasApi {
    @GET("api/alertas")
    suspend fun listar(@Query("limite") limite: Int = 200): Response<ListaAlertasRespuesta>

    @POST("api/alertas")
    suspend fun crear(@Body cuerpo: CrearAlertaCuerpo): Response<DetalleAlertaRespuesta>

    @PATCH("api/alertas/{id}/estado")
    suspend fun cambiarEstado(
        @Path("id") id: Long,
        @Body cuerpo: CambiarEstadoCuerpo
    ): Response<DetalleAlertaRespuesta>

    @POST("api/alertas/detectar")
    suspend fun detectar(): Response<DeteccionRespuesta>
}
