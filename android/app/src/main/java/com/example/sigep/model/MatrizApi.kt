package com.example.sigep.model

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

// Respuestas de api/matriz y api/recomendaciones. Casi todo es opcional: Gson no aplica los valores por defecto si falta el campo.

data class CeldaCamaDto(
    val tipo: String? = null,
    val total: Int? = null,
    val ocupadas: Int? = null,
    val libres: Int? = null,
    val demanda: Int? = null,
    val reserva: Int? = null,
    val balance: Int? = null,
    val estado: String? = null
)

data class InventarioMatrizDto(val estado: String? = null, val items_bajo_minimo: Int? = null)

data class PersonalMatrizDto(val estado: String? = null, val total: Int? = null, val disponibles: Int? = null)

data class IpsMatrizDto(
    val ips_id: Long,
    val ips: String? = null,
    val nivel_atencion: Int? = null,
    val latitud: Double? = null,
    val longitud: Double? = null,
    val estado: String? = null,
    val camas: List<CeldaCamaDto>? = null,
    val inventario: InventarioMatrizDto? = null,
    val personal: PersonalMatrizDto? = null
)

/** Fila municipal: camas por tipo (cama) o personal de salud (personal). */
data class RecursoMatrizDto(
    val tipo: String? = null,
    val clave: String? = null,
    val etiqueta: String? = null,
    val total: Int? = null,
    val ocupadas: Int? = null,
    val libres: Int? = null,
    val demanda: Int? = null,
    val balance: Int? = null,
    val estado: String? = null
)

data class IpsAsignadaDto(val id: Long? = null, val nombre: String? = null, val distancia_m: Int? = null)

data class DemandaCamasDto(val general: Int? = null, val uci: Int? = null, val urgencias: Int? = null)

data class AlertasActivasDto(val critica: Int? = null, val alta: Int? = null, val moderada: Int? = null)

data class AlbergueMatrizDto(
    val albergue_id: Long,
    val albergue: String? = null,
    val latitud: Double? = null,
    val longitud: Double? = null,
    val personas_alojadas: Int? = null,
    val ips_asignada: IpsAsignadaDto? = null,
    val demanda: DemandaCamasDto? = null,
    val alertas_activas: AlertasActivasDto? = null,
    val personal_requerido: Int? = null
)

data class ResumenMatrizDto(
    val ips: Int? = null,
    val ips_en_deficit: Int? = null,
    val ips_ajustadas: Int? = null,
    val albergues: Int? = null,
    val albergues_sin_ips: Int? = null,
    val demanda_camas: Int? = null
)

data class MatrizRespuesta(
    val generada_en: String? = null,
    val resumen: ResumenMatrizDto? = null,
    val recursos: List<RecursoMatrizDto>? = null,
    val ips: List<IpsMatrizDto>? = null,
    val albergues: List<AlbergueMatrizDto>? = null
)

data class CentroDto(val tipo: String? = null, val id: Long? = null, val nombre: String? = null)

data class RecomendacionDto(
    val id: Long,
    val tipo: String? = null,
    val descripcion: String? = null,
    val cantidad: Int? = null,
    val origen: CentroDto? = null,
    val destino: CentroDto? = null,
    val justificacion: String? = null,
    val estado: String? = null,
    val generada_en: String? = null,
    val decidida_en: String? = null
)

data class ListaRecomendacionesRespuesta(
    val total: Int = 0,
    val sugeridas: Int? = null,
    val recomendaciones: List<RecomendacionDto>? = null
)

data class SinCubrirDto(
    val tipo: String? = null,
    val recurso: String? = null,
    val centro: String? = null,
    val faltante: Int? = null,
    val prioridad: Int? = null
)

data class GenerarRespuesta(
    val generadas: Int? = null,
    val reemplazadas: Int? = null,
    val ya_aprobadas: Int? = null,
    val sin_cubrir: List<SinCubrirDto>? = null
)

data class DecisionCuerpo(val estado: String)

data class DecisionRespuesta(val recomendacion: RecomendacionDto? = null)

interface MatrizApi {
    @GET("api/matriz")
    suspend fun matriz(): Response<MatrizRespuesta>

    @GET("api/recomendaciones")
    suspend fun recomendaciones(@Query("limite") limite: Int = 200): Response<ListaRecomendacionesRespuesta>

    @POST("api/recomendaciones/generar")
    suspend fun generar(): Response<GenerarRespuesta>

    @PATCH("api/recomendaciones/{id}/estado")
    suspend fun decidir(@Path("id") id: Long, @Body cuerpo: DecisionCuerpo): Response<DecisionRespuesta>
}
