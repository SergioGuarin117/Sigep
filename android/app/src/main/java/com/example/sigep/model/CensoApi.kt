package com.example.sigep.model

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Albergue tal como lo entrega GET api/albergues. */
data class AlbergueDto(
    val id: Long,
    val nombre: String,
    val direccion: String? = null,
    val latitud: Double? = null,
    val longitud: Double? = null,
    val capacidad_personas: Int = 0,
    val personas_alojadas: Int = 0,
    val ocupacion_porcentaje: Int? = null,
    val activo: Boolean = true
)

data class ListaAlberguesRespuesta(
    val albergues: List<AlbergueDto> = emptyList()
)

/** Cuerpo de POST api/albergues: los campos en null no se envian. Latitud y longitud van juntas o ninguna. */
data class AlbergueNuevo(
    val nombre: String,
    val direccion: String? = null,
    val capacidad_personas: Int,
    val latitud: Double? = null,
    val longitud: Double? = null
)

/** Respuesta de POST api/albergues (201). */
data class AlbergueCreadoRespuesta(
    val albergue: AlbergueDto? = null
)

interface AlberguesApi {
    @GET("api/albergues")
    suspend fun listar(): Response<ListaAlberguesRespuesta>

    @POST("api/albergues")
    suspend fun crear(@Body cuerpo: AlbergueNuevo): Response<AlbergueCreadoRespuesta>
}

/** Paciente tal como lo entrega la API de censo. El codigo viene como "P-001". */
data class PacienteDto(
    val id: Long,
    val codigo: String? = null,
    val nombres: String,
    val apellidos: String,
    val tipo_sangre: String? = null,
    val observaciones: String? = null,
    val albergue_id: Long? = null,
    val cerrado: Boolean = false,
    val creado_en: String? = null,
    val gestante: Boolean = false,
    val condiciones_previas: String? = null,
    val triage: TriageResumenDto? = null
)

/** Resumen del triage vigente dentro de un paciente. */
data class TriageResumenDto(
    val evaluacion_id: Long,
    val nivel_sugerido: String? = null,
    val nivel_final: String? = null,
    val sindrome: String? = null,
    val estado_clinico: String? = null,
    val requiere_traslado: Boolean = false,
    val evaluado_en: String? = null
)

data class ListaPacientesRespuesta(
    val total: Int = 0,
    val pacientes: List<PacienteDto> = emptyList()
)

/** Cuerpo de POST api/pacientes: los campos en null no se envian. */
data class PacienteNuevo(
    val nombres: String,
    val apellidos: String,
    val tipo_sangre: String? = null,
    val observaciones: String? = null,
    val albergue_id: Long? = null,
    // Van juntos o ninguno (el servidor exige el par).
    val tipo_documento: String? = null,
    val numero_documento: String? = null
)

/** Cuerpo de PATCH api/pacientes/{id}: los campos en null no se envian. */
data class CambioPaciente(
    val cerrado: Boolean? = null,
    val gestante: Boolean? = null,
    val condiciones_previas: String? = null
)

data class PacienteRespuesta(
    val mensaje: String? = null,
    val paciente: PacienteDto? = null,
    val error: String? = null
)

interface PacientesApi {
    @GET("api/pacientes")
    suspend fun listar(
        @Query("limite") limite: Int = 200,
        @Query("desplazamiento") desplazamiento: Int = 0
    ): Response<ListaPacientesRespuesta>

    /** `clave` (UUID) permite reintentar sin duplicar: el servidor devuelve el paciente ya creado. */
    @POST("api/pacientes")
    suspend fun crear(
        @Body paciente: PacienteNuevo,
        @Header("Idempotency-Key") clave: String? = null
    ): Response<PacienteRespuesta>

    @PATCH("api/pacientes/{id}")
    suspend fun actualizar(
        @Path("id") id: Long,
        @Body cambio: CambioPaciente
    ): Response<PacienteRespuesta>
}
