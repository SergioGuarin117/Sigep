package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertasReglasTest {

    @Test
    fun crear_alertas_depende_del_rol() {
        assertTrue(puedeCrearAlertas(Rol.COORDINADOR_MUNICIPAL))
        assertTrue(puedeCrearAlertas(Rol.MEDICO_TRIAGE))
        assertTrue(puedeCrearAlertas(Rol.ADMIN_ALBERGUE))
        assertTrue(puedeCrearAlertas(Rol.BRIGADISTA))
        assertFalse(puedeCrearAlertas(Rol.DIRECTOR_IPS))
    }

    @Test
    fun crear_en_un_albergue_concreto() {
        // Coordinador y médico: cualquier albergue o todo el municipio (null).
        assertTrue(puedeCrearAlertaEn(Rol.COORDINADOR_MUNICIPAL, null, 5))
        assertTrue(puedeCrearAlertaEn(Rol.MEDICO_TRIAGE, null, null))
        // Administrador y brigadista: solo el propio, nunca sin albergue.
        assertTrue(puedeCrearAlertaEn(Rol.ADMIN_ALBERGUE, 2, 2))
        assertTrue(puedeCrearAlertaEn(Rol.BRIGADISTA, 2, 2))
        assertFalse(puedeCrearAlertaEn(Rol.BRIGADISTA, 2, 3))
        assertFalse(puedeCrearAlertaEn(Rol.BRIGADISTA, 2, null))
        assertFalse(puedeCrearAlertaEn(Rol.ADMIN_ALBERGUE, null, null))
        assertFalse(puedeCrearAlertaEn(Rol.DIRECTOR_IPS, 2, 2))
    }

    @Test
    fun cambiar_estado() {
        assertTrue(puedeCambiarEstadoAlerta(Rol.COORDINADOR_MUNICIPAL, null, 7, false, false))
        assertTrue(puedeCambiarEstadoAlerta(Rol.MEDICO_TRIAGE, null, 7, false, true))
        assertTrue(puedeCambiarEstadoAlerta(Rol.ADMIN_ALBERGUE, 7, 7, false, false))
        assertFalse(puedeCambiarEstadoAlerta(Rol.ADMIN_ALBERGUE, 7, 8, false, false))
        assertFalse(puedeCambiarEstadoAlerta(Rol.ADMIN_ALBERGUE, 7, null, false, false))
        assertFalse(puedeCambiarEstadoAlerta(Rol.BRIGADISTA, 7, 7, false, false))
        assertFalse(puedeCambiarEstadoAlerta(Rol.DIRECTOR_IPS, null, 7, false, false))
    }

    @Test
    fun reabrir_una_resuelta_solo_el_coordinador() {
        assertTrue(puedeCambiarEstadoAlerta(Rol.COORDINADOR_MUNICIPAL, null, 7, true, false))
        assertFalse(puedeCambiarEstadoAlerta(Rol.MEDICO_TRIAGE, null, 7, true, false))
        assertFalse(puedeCambiarEstadoAlerta(Rol.ADMIN_ALBERGUE, 7, 7, true, false))
        // Dejarla resuelta sigue permitido.
        assertTrue(puedeCambiarEstadoAlerta(Rol.MEDICO_TRIAGE, null, 7, true, true))
    }

    @Test
    fun buscar_brotes_solo_coordinador() {
        assertTrue(puedeBuscarBrotes(Rol.COORDINADOR_MUNICIPAL))
        assertFalse(puedeBuscarBrotes(Rol.MEDICO_TRIAGE))
        assertFalse(puedeBuscarBrotes(Rol.ADMIN_ALBERGUE))
    }

    @Test
    fun resumen_de_la_deteccion() {
        assertEquals("No se detectaron brotes con los datos actuales.", resumenDeteccion(0, 0, 0))
        assertEquals("3 alerta(s) nueva(s).", resumenDeteccion(3, 0, 3))
        assertEquals("2 actualizada(s).", resumenDeteccion(0, 2, 2))
        assertEquals("1 alerta(s) nueva(s) y 2 actualizada(s).", resumenDeteccion(1, 2, 3))
        assertTrue(resumenDeteccion(0, 0, 2).contains("2 brote(s)"))
    }

    @Test
    fun textos_y_porcentajes() {
        assertEquals("Gastrointestinal", etiquetaSindromeAlerta("gastrointestinal"))
        assertEquals("Sin clasificar", etiquetaSindromeAlerta(null))
        assertEquals("Sin clasificar", etiquetaSindromeAlerta("ebola"))
        assertEquals(99, porcentajeRiesgo(0.999))
        assertEquals(0, porcentajeRiesgo(0.0))
        assertEquals(100, porcentajeRiesgo(1.2))
        assertNull(porcentajeRiesgo(null))
        assertEquals(5, SINDROMES_ALERTA.size)
    }
}
