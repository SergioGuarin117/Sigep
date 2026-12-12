package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsignacionReglasTest {

    private fun usuario(
        rol: String,
        albergue: Long? = null,
        ips: Long? = null,
        activo: Boolean = true
    ) = UsuarioAdmin(
        id = 7, nombre = "Ana", apellido = "Ruiz", correo = "ana@sigep.co",
        rol = rol, albergue_id = albergue, ips_id = ips, activo = activo
    )

    private val albergues = listOf(OpcionAsignacion(1, "La Rivera"), OpcionAsignacion(2, "El Pinar"))

    @Test
    fun cada_rol_lleva_su_propia_asignacion() {
        assertEquals(TipoAsignacion.ALBERGUE, asignacionDeRol(Rol.ADMIN_ALBERGUE))
        assertEquals(TipoAsignacion.ALBERGUE, asignacionDeRol(Rol.BRIGADISTA))
        assertEquals(TipoAsignacion.IPS, asignacionDeRol(Rol.DIRECTOR_IPS))
        assertNull(asignacionDeRol(Rol.MEDICO_TRIAGE))
        assertNull(asignacionDeRol(Rol.COORDINADOR_MUNICIPAL))
    }

    @Test
    fun los_campos_coinciden_con_los_del_servidor() {
        assertEquals("albergue_id", TipoAsignacion.ALBERGUE.nombreDelCampo)
        assertEquals("ips_id", TipoAsignacion.IPS.nombreDelCampo)
    }

    @Test
    fun sin_cambios_el_mapa_va_vacio() {
        val u = usuario("admin_albergue", albergue = 1)
        assertTrue(construirCambioUsuario(u, Rol.ADMIN_ALBERGUE, true, 1, null).isEmpty())
    }

    @Test
    fun asignar_albergue_envia_solo_ese_campo() {
        val u = usuario("admin_albergue")
        val c = construirCambioUsuario(u, Rol.ADMIN_ALBERGUE, true, 2, null)
        assertEquals(mapOf<String, Any?>("albergue_id" to 2L), c)
    }

    @Test
    fun quitar_la_asignacion_envia_null_explicito() {
        val u = usuario("admin_albergue", albergue = 1)
        val c = construirCambioUsuario(u, Rol.ADMIN_ALBERGUE, true, null, null)
        assertTrue(c.containsKey("albergue_id"))
        assertNull(c["albergue_id"])
        assertEquals(1, c.size)
    }

    @Test
    fun el_brigadista_tambien_recibe_albergue() {
        val u = usuario("brigadista")
        val c = construirCambioUsuario(u, Rol.BRIGADISTA, true, 1, null)
        assertEquals(mapOf<String, Any?>("albergue_id" to 1L), c)
    }

    @Test
    fun asignar_ips_a_un_director() {
        val u = usuario("director_ips")
        val c = construirCambioUsuario(u, Rol.DIRECTOR_IPS, true, null, 3)
        assertEquals(mapOf<String, Any?>("ips_id" to 3L), c)
    }

    @Test
    fun cambiar_de_rol_y_asignar_va_en_un_solo_cuerpo() {
        val u = usuario("medico_triage")
        val c = construirCambioUsuario(u, Rol.ADMIN_ALBERGUE, true, 2, null)
        assertEquals("admin_albergue", c["rol"])
        assertEquals(2L, c["albergue_id"])
        assertEquals(2, c.size)
    }

    @Test
    fun un_rol_sin_asignacion_no_envia_albergue_ni_ips() {
        val u = usuario("medico_triage", albergue = 1, ips = 2)
        val c = construirCambioUsuario(u, Rol.MEDICO_TRIAGE, false, 5, 6)
        assertEquals(mapOf<String, Any?>("activo" to false), c)
    }

    @Test
    fun el_albergue_elegido_no_se_envia_si_el_rol_final_usa_ips() {
        val u = usuario("brigadista")
        val c = construirCambioUsuario(u, Rol.DIRECTOR_IPS, true, 9, 4)
        assertFalse(c.containsKey("albergue_id"))
        assertEquals(4L, c["ips_id"])
    }

    @Test
    fun el_json_conserva_el_null() {
        val json = cuerpoJsonDeCambios(mapOf("albergue_id" to null))
        assertEquals("{\"albergue_id\":null}", json)
    }

    @Test
    fun el_json_lleva_texto_numero_y_booleano() {
        val json = cuerpoJsonDeCambios(linkedMapOf("rol" to "admin_albergue", "albergue_id" to 2L, "activo" to false))
        assertEquals("{\"rol\":\"admin_albergue\",\"albergue_id\":2,\"activo\":false}", json)
    }

    @Test
    fun la_asignacion_actual_que_no_esta_en_la_lista_se_conserva() {
        val opciones = opcionesAsignacion(albergues, 99, TipoAsignacion.ALBERGUE)
        assertEquals(3, opciones.size)
        assertEquals("Albergue n.º 99", nombreAsignacion(opciones, 99))
        assertEquals("IPS n.º 5", opcionesAsignacion(emptyList(), 5, TipoAsignacion.IPS).single().nombre)
    }

    @Test
    fun la_lista_no_cambia_si_la_asignacion_ya_esta() {
        assertEquals(albergues, opcionesAsignacion(albergues, 2, TipoAsignacion.ALBERGUE))
        assertEquals(albergues, opcionesAsignacion(albergues, null, TipoAsignacion.ALBERGUE))
    }

    @Test
    fun nombre_e_id_se_traducen_en_ambos_sentidos() {
        assertEquals("El Pinar", nombreAsignacion(albergues, 2))
        assertEquals(OPCION_SIN_ASIGNAR, nombreAsignacion(albergues, null))
        assertEquals(1L, idDeAsignacion(albergues, "La Rivera"))
        assertNull(idDeAsignacion(albergues, OPCION_SIN_ASIGNAR))
    }

    @Test
    fun la_tarjeta_dice_a_donde_pertenece_cada_persona() {
        assertEquals("Albergue: El Pinar", textoAsignacion(usuario("admin_albergue", albergue = 2), "El Pinar", null))
        assertEquals("Sin albergue asignado", textoAsignacion(usuario("admin_albergue"), null, null))
        assertEquals("IPS: Centro de Salud Norte", textoAsignacion(usuario("director_ips", ips = 1), null, "Centro de Salud Norte"))
        assertEquals("Sin IPS asignada", textoAsignacion(usuario("director_ips"), null, null))
        assertEquals("IPS: n.º 4", textoAsignacion(usuario("director_ips", ips = 4), null, null))
        assertEquals("Albergue: La Rivera", textoAsignacion(usuario("brigadista", albergue = 1), "La Rivera", null))
        assertNull(textoAsignacion(usuario("medico_triage"), null, null))
        assertNull(textoAsignacion(usuario("coordinador_municipal"), null, null))
    }
}
