package com.example.sigep.model

import com.google.gson.GsonBuilder

/**
 * Reglas de la asignacion de albergue o IPS a una persona (pantalla Usuarios).
 *
 * El servidor usa la asignacion asi: el brigadista y el administrador de albergue trabajan solo en SU
 * albergue (factores de riesgo, alertas) y el director de IPS edita la capacidad de SU IPS. El medico
 * de triage y el coordinador no dependen de ninguna asignacion.
 */
enum class TipoAsignacion(val etiqueta: String, val nombreDelCampo: String) {
    ALBERGUE("Albergue asignado", "albergue_id"),
    IPS("IPS asignada", "ips_id")
}

/** Texto de la opcion que deja a la persona sin albergue o IPS. */
const val OPCION_SIN_ASIGNAR = "Sin asignar"

/** Que se le puede asignar a cada rol; null si el rol no lleva asignacion. */
fun asignacionDeRol(rol: Rol): TipoAsignacion? = when (rol) {
    Rol.BRIGADISTA, Rol.ADMIN_ALBERGUE -> TipoAsignacion.ALBERGUE
    Rol.DIRECTOR_IPS -> TipoAsignacion.IPS
    else -> null
}

/** Una opcion del selector: el id que viaja al servidor y el nombre que ve la persona. */
data class OpcionAsignacion(val id: Long, val nombre: String)

/**
 * Opciones del selector. Si la asignacion actual no esta en la lista (por ejemplo un albergue que
 * se desactivo) se agrega igual, para que la pantalla no la oculte ni la borre sin querer.
 */
fun opcionesAsignacion(
    disponibles: List<OpcionAsignacion>,
    actualId: Long?,
    tipo: TipoAsignacion
): List<OpcionAsignacion> {
    if (actualId == null || disponibles.any { it.id == actualId }) return disponibles
    val rotulo = if (tipo == TipoAsignacion.ALBERGUE) "Albergue" else "IPS"
    return disponibles + OpcionAsignacion(actualId, "$rotulo n.º $actualId")
}

/** Nombre que se muestra para una asignacion; el de "sin asignar" si no hay ninguna. */
fun nombreAsignacion(opciones: List<OpcionAsignacion>, id: Long?): String =
    opciones.firstOrNull { it.id == id }?.nombre ?: OPCION_SIN_ASIGNAR

/** Id de la opcion elegida en el selector; null si eligio "Sin asignar". */
fun idDeAsignacion(opciones: List<OpcionAsignacion>, nombre: String): Long? =
    opciones.firstOrNull { it.nombre == nombre }?.id

/**
 * Linea de la tarjeta de la lista: a que albergue o IPS pertenece la persona.
 * null para los roles que no llevan asignacion.
 */
fun textoAsignacion(usuario: UsuarioAdmin, nombreAlbergue: String?, nombreIps: String?): String? =
    when (asignacionDeRol(Rol.desdeValor(usuario.rol))) {
        TipoAsignacion.ALBERGUE ->
            if (usuario.albergue_id == null) "Sin albergue asignado"
            else "Albergue: ${nombreAlbergue ?: "n.º ${usuario.albergue_id}"}"
        TipoAsignacion.IPS ->
            if (usuario.ips_id == null) "Sin IPS asignada"
            else "IPS: ${nombreIps ?: "n.º ${usuario.ips_id}"}"
        null -> null
    }

/**
 * Cuerpo del PATCH: solo lo que cambio. Una asignacion se envia solo si el rol final la usa
 * y su valor es distinto del actual; null en el mapa significa "quitar la asignacion".
 * Si no cambio nada devuelve un mapa vacio y no hace falta llamar al servidor.
 */
fun construirCambioUsuario(
    usuario: UsuarioAdmin,
    rol: Rol,
    activo: Boolean,
    albergueId: Long?,
    ipsId: Long?
): Map<String, Any?> {
    val cambios = LinkedHashMap<String, Any?>()
    if (rol.valor != usuario.rol) cambios["rol"] = rol.valor
    if (activo != usuario.activo) cambios["activo"] = activo
    when (asignacionDeRol(rol)) {
        TipoAsignacion.ALBERGUE ->
            if (albergueId != usuario.albergue_id) cambios[TipoAsignacion.ALBERGUE.nombreDelCampo] = albergueId
        TipoAsignacion.IPS ->
            if (ipsId != usuario.ips_id) cambios[TipoAsignacion.IPS.nombreDelCampo] = ipsId
        null -> Unit
    }
    return cambios
}

/** JSON del cuerpo. Gson omite los null por defecto, y aqui un null es una orden ("quitar"). */
fun cuerpoJsonDeCambios(cambios: Map<String, Any?>): String =
    GsonBuilder().serializeNulls().create().toJson(cambios)
