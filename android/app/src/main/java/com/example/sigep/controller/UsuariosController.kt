package com.example.sigep.controller

import com.example.sigep.model.RetrofitClient
import com.example.sigep.model.UsuarioAdmin
import com.example.sigep.model.cuerpoJsonDeCambios
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

sealed interface ResultadoListaUsuarios {
    data class Exito(val usuarios: List<UsuarioAdmin>) : ResultadoListaUsuarios
    data object SinPermiso : ResultadoListaUsuarios
    data object SinConexion : ResultadoListaUsuarios
    data class Error(val codigo: Int) : ResultadoListaUsuarios
}

sealed interface ResultadoCambioUsuario {
    data class Exito(val usuario: UsuarioAdmin) : ResultadoCambioUsuario
    data class Rechazado(val mensaje: String) : ResultadoCambioUsuario
    data object SinConexion : ResultadoCambioUsuario
}

/** Controlador de la gestion de usuarios (solo coordinador municipal). */
object UsuariosController {

    suspend fun listar(rol: String?, busqueda: String): ResultadoListaUsuarios {
        return try {
            val respuesta = RetrofitClient.usuariosApi.listar(
                rol = rol,
                busqueda = busqueda.trim().ifBlank { null }
            )
            when {
                respuesta.isSuccessful ->
                    ResultadoListaUsuarios.Exito(respuesta.body()?.usuarios.orEmpty())
                respuesta.code() == 403 -> ResultadoListaUsuarios.SinPermiso
                else -> ResultadoListaUsuarios.Error(respuesta.code())
            }
        } catch (e: Exception) {
            ResultadoListaUsuarios.SinConexion
        }
    }

    /** `cambios` sale de construirCambioUsuario: rol, activo, albergue_id o ips_id (null = quitar). */
    suspend fun cambiar(id: Long, cambios: Map<String, Any?>): ResultadoCambioUsuario {
        return try {
            val cuerpo = cuerpoJsonDeCambios(cambios).toRequestBody("application/json; charset=utf-8".toMediaType())
            val respuesta = RetrofitClient.usuariosApi.actualizar(id, cuerpo)
            val usuario = respuesta.body()?.usuario
            if (respuesta.isSuccessful && usuario != null) {
                ResultadoCambioUsuario.Exito(usuario)
            } else {
                ResultadoCambioUsuario.Rechazado(mensajeDeError(respuesta.errorBody()?.string(), respuesta.code()))
            }
        } catch (e: Exception) {
            ResultadoCambioUsuario.SinConexion
        }
    }

    private fun mensajeDeError(cuerpo: String?, codigo: Int): String {
        val texto = try {
            cuerpo?.let { JSONObject(it).optString("error") }
        } catch (e: Exception) {
            null
        }
        return texto?.takeIf { it.isNotBlank() } ?: "El servidor rechazó el cambio ($codigo)."
    }
}
