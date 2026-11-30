package com.example.sigep.model

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

// ---------- IPS y capacidad hospitalaria (api/ips) ----------

data class SemaforoDto(
    val nivel: String? = null,
    val motivos: List<String> = emptyList()
)

data class ResumenCamasDto(
    val total: Int = 0,
    val ocupadas: Int = 0,
    val disponibles: Int = 0,
    val ocupacion_porcentaje: Int? = null
)

data class PersonalResumenDto(
    val total: Int = 0,
    val disponibles: Int = 0
)

/** Fila de GET api/ips (version corta, con semaforo). */
data class IpsResumenDto(
    val id: Long,
    val nombre: String,
    val nivel_atencion: Int? = null,
    val direccion: String? = null,
    val activo: Boolean = true,
    val camas: ResumenCamasDto = ResumenCamasDto(),
    val inventario_bajo_minimo: Int = 0,
    val personal: PersonalResumenDto = PersonalResumenDto(),
    val semaforo: SemaforoDto = SemaforoDto()
)

data class ListaIpsRespuesta(
    val total: Int = 0,
    val ips: List<IpsResumenDto> = emptyList()
)

data class CamaDto(
    val id: Long,
    val tipo: String,
    val total: Int = 0,
    val ocupadas: Int = 0,
    val disponibles: Int = 0,
    val ocupacion_porcentaje: Int? = null
)

data class ItemInventarioDto(
    val id: Long,
    val categoria: String,
    val nombre: String,
    val unidad: String = "unidad",
    val cantidad: Int = 0,
    val stock_minimo: Int = 0,
    val bajo_minimo: Boolean = false
)

data class PersonalDto(
    val id: Long,
    val perfil: String,
    val total: Int = 0,
    val disponibles: Int = 0
)

/** GET api/ips/{id}: capacidad completa de una IPS. */
data class IpsDetalleDto(
    val id: Long,
    val nombre: String,
    val nivel_atencion: Int? = null,
    val direccion: String? = null,
    val activo: Boolean = true,
    val camas: List<CamaDto> = emptyList(),
    val inventario: List<ItemInventarioDto> = emptyList(),
    val personal: List<PersonalDto> = emptyList(),
    val semaforo: SemaforoDto = SemaforoDto()
)

data class DetalleIpsRespuesta(val ips: IpsDetalleDto? = null)

/** Cuerpos de los PUT (crean o actualizan segun tipo, categoria+nombre o perfil). */
data class CamaCuerpo(val tipo: String, val total: Int, val ocupadas: Int)

data class InventarioCuerpo(
    val categoria: String,
    val nombre: String,
    val cantidad: Int,
    val stock_minimo: Int,
    val unidad: String? = null
)

data class PersonalCuerpo(val perfil: String, val total: Int, val disponibles: Int)

// ---------- Riesgo de albergues ----------

data class FactoresDto(
    val calidad_agua: String? = null,
    val hacinamiento: String? = null,
    val manejo_desechos: String? = null
)

/** Fila de GET api/riesgo/albergues. */
data class RiesgoAlbergueDto(
    val albergue_id: Long,
    val albergue: String,
    val nivel: String? = null,
    val puntaje: Int? = null,
    val factores: FactoresDto? = null,
    val motivos: List<String> = emptyList(),
    val desactualizado: Boolean = false,
    val registrado_en: String? = null
)

data class ResumenRiesgoRespuesta(
    val total: Int = 0,
    val conteo: Map<String, Int> = emptyMap(),
    val albergues: List<RiesgoAlbergueDto> = emptyList()
)

data class RegistroRiesgoDto(
    val id: Long,
    val calidad_agua: String,
    val hacinamiento: String,
    val manejo_desechos: String,
    val personas_alojadas: Int? = null,
    val observaciones: String? = null,
    val registrado_por_nombre: String? = null,
    val registrado_en: String? = null
)

data class HistorialRiesgoRespuesta(
    val total: Int = 0,
    val registros: List<RegistroRiesgoDto> = emptyList()
)

/** Cuerpo de POST api/albergues/{id}/factores-riesgo. */
data class FactoresCuerpo(
    val calidad_agua: String,
    val hacinamiento: String,
    val manejo_desechos: String,
    val observaciones: String? = null
)

interface RedApi {
    @GET("api/ips")
    suspend fun listarIps(): Response<ListaIpsRespuesta>

    @GET("api/ips/{id}")
    suspend fun detalleIps(@Path("id") id: Long): Response<DetalleIpsRespuesta>

    @PUT("api/ips/{id}/camas")
    suspend fun guardarCama(@Path("id") id: Long, @Body cuerpo: CamaCuerpo): Response<ResponseBody>

    @PUT("api/ips/{id}/inventario")
    suspend fun guardarInventario(@Path("id") id: Long, @Body cuerpo: InventarioCuerpo): Response<ResponseBody>

    @PUT("api/ips/{id}/personal")
    suspend fun guardarPersonal(@Path("id") id: Long, @Body cuerpo: PersonalCuerpo): Response<ResponseBody>

    @GET("api/riesgo/albergues")
    suspend fun resumenRiesgo(): Response<ResumenRiesgoRespuesta>

    @GET("api/albergues/{id}/factores-riesgo")
    suspend fun historialRiesgo(
        @Path("id") id: Long,
        @Query("limite") limite: Int = 10
    ): Response<HistorialRiesgoRespuesta>

    @POST("api/albergues/{id}/factores-riesgo")
    suspend fun registrarFactores(@Path("id") id: Long, @Body cuerpo: FactoresCuerpo): Response<ResponseBody>
}
