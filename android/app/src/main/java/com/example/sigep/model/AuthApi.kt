package com.example.sigep.model

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

data class AuthRequest(
    val correo: String,
    val contrasena: String
)

data class RegistroRequest(
    val nombre: String,
    val apellido: String,
    val correo: String,
    val contrasena: String
)

data class UsuarioRespuesta(
    val id: Long,
    val correo: String,
    val rol: String,
    val nombre: String? = null,
    val apellido: String? = null,
    val albergue_id: Long? = null,
    val ips_id: Long? = null
)

data class AuthRespuesta(
    val mensaje: String? = null,
    val token: String? = null,
    val usuario: UsuarioRespuesta? = null,
    val error: String? = null
)

/** Respuesta de GET api/auth/yo (perfil del usuario con la sesion abierta). */
data class PerfilRespuesta(
    val usuario: UsuarioRespuesta? = null,
    val error: String? = null
)

interface AuthApi {
    @POST("api/auth/login")
    suspend fun iniciarSesion(
        @Body solicitud: AuthRequest
    ): Response<AuthRespuesta>

    @POST("api/auth/register")
    suspend fun crearCuenta(
        @Body solicitud: RegistroRequest
    ): Response<AuthRespuesta>

    @GET("api/auth/yo")
    suspend fun perfil(): Response<PerfilRespuesta>
}
