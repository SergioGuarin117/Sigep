package com.example.sigep.controller

import android.util.Log
import com.example.sigep.model.AuthRequest
import com.example.sigep.model.AutenticacionReglas
import com.example.sigep.model.RegistroRequest
import com.example.sigep.model.RetrofitClient

/** Resultado de intentar iniciar sesion. La vista decide como mostrarlo. */
sealed interface ResultadoLogin {
    data class Exito(val nombre: String) : ResultadoLogin
    data object CredencialesInvalidas : ResultadoLogin
    /** El servidor bloqueo temporalmente los intentos (429). */
    data class DemasiadosIntentos(val segundos: Int) : ResultadoLogin
    data class ErrorServidor(val codigo: Int) : ResultadoLogin
    data object SinConexion : ResultadoLogin
}

/** Resultado de intentar crear una cuenta. */
sealed interface ResultadoRegistro {
    /** [sesionIniciada] es false si la cuenta se creo pero el inicio automatico fallo. */
    data class Exito(val mensaje: String?, val sesionIniciada: Boolean) : ResultadoRegistro
    data object Rechazado : ResultadoRegistro
    data class DemasiadosIntentos(val segundos: Int) : ResultadoRegistro
    data class Falla(val detalle: String) : ResultadoRegistro
}

/** Controlador de autenticacion: habla con el modelo (API) y devuelve resultados. */
object AuthController {

    suspend fun iniciarSesion(correo: String, contrasena: String): ResultadoLogin {
        return try {
            val respuesta = RetrofitClient.authApi.iniciarSesion(
                AuthRequest(correo = correo.trim(), contrasena = contrasena)
            )
            when {
                respuesta.isSuccessful -> {
                    val token = respuesta.body()?.token
                    val usuario = respuesta.body()?.usuario
                    if (token.isNullOrBlank() || usuario == null) {
                        ResultadoLogin.ErrorServidor(respuesta.code())
                    } else {
                        val nombreRespaldo = correo.trim().substringBefore("@")
                        SesionController.abrirSesion(token, usuario, nombreRespaldo)
                        ResultadoLogin.Exito(
                            usuario.nombre?.takeIf { it.isNotBlank() } ?: nombreRespaldo
                        )
                    }
                }
                respuesta.code() == 401 -> ResultadoLogin.CredencialesInvalidas
                respuesta.code() == 429 -> ResultadoLogin.DemasiadosIntentos(
                    AutenticacionReglas.segundosDeEspera(respuesta.headers()["Retry-After"])
                )
                else -> ResultadoLogin.ErrorServidor(respuesta.code())
            }
        } catch (e: Exception) {
            Log.e("SIGEP", "Fallo al iniciar sesion", e)
            ResultadoLogin.SinConexion
        }
    }

    suspend fun crearCuenta(
        nombre: String,
        apellido: String,
        correo: String,
        contrasena: String
    ): ResultadoRegistro {
        return try {
            val respuesta = RetrofitClient.authApi.crearCuenta(
                RegistroRequest(
                    nombre = nombre.trim(),
                    apellido = apellido.trim(),
                    correo = correo.trim(),
                    contrasena = contrasena
                )
            )
            if (respuesta.isSuccessful) {
                // El registro no devuelve token: se inicia sesion con los mismos datos.
                val inicio = iniciarSesion(correo, contrasena)
                ResultadoRegistro.Exito(
                    mensaje = respuesta.body()?.mensaje,
                    sesionIniciada = inicio is ResultadoLogin.Exito
                )
            } else if (respuesta.code() == 429) {
                ResultadoRegistro.DemasiadosIntentos(
                    AutenticacionReglas.segundosDeEspera(respuesta.headers()["Retry-After"])
                )
            } else {
                ResultadoRegistro.Rechazado
            }
        } catch (e: Exception) {
            Log.e("SIGEP", "Fallo al crear la cuenta", e)
            ResultadoRegistro.Falla(e.toString())
        }
    }
}
