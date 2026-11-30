package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapacidadReglasTest {

    @Test
    fun semaforo_desconocido_o_nulo_es_sin_datos() {
        assertEquals(NivelSemaforo.SIN_DATOS, NivelSemaforo.desdeValor(null))
        assertEquals(NivelSemaforo.SIN_DATOS, NivelSemaforo.desdeValor("morado"))
        assertEquals(NivelSemaforo.ROJO, NivelSemaforo.desdeValor("rojo"))
        assertEquals(NivelSemaforo.VERDE, NivelSemaforo.desdeValor("verde"))
    }

    @Test
    fun riesgo_desconocido_es_sin_datos() {
        assertEquals(NivelRiesgo.SIN_DATOS, NivelRiesgo.desdeValor(null))
        assertEquals(NivelRiesgo.ALTO, NivelRiesgo.desdeValor("alto"))
        assertEquals(NivelRiesgo.SIN_DATOS, NivelRiesgo.desdeValor("sin_datos"))
    }

    @Test
    fun coordinador_edita_cualquier_ips_y_director_solo_la_suya() {
        assertTrue(puedeEditarIps(Rol.COORDINADOR_MUNICIPAL, null, 5))
        assertTrue(puedeEditarIps(Rol.DIRECTOR_IPS, 5, 5))
        assertFalse(puedeEditarIps(Rol.DIRECTOR_IPS, 5, 6))
        assertFalse(puedeEditarIps(Rol.DIRECTOR_IPS, null, 5))
        assertFalse(puedeEditarIps(Rol.MEDICO_TRIAGE, 5, 5))
        assertFalse(puedeEditarIps(Rol.ADMIN_ALBERGUE, 5, 5))
    }

    @Test
    fun riesgo_lo_registra_coordinador_o_personal_del_propio_albergue() {
        assertTrue(puedeRegistrarRiesgo(Rol.COORDINADOR_MUNICIPAL, null, 2))
        assertTrue(puedeRegistrarRiesgo(Rol.ADMIN_ALBERGUE, 2, 2))
        assertTrue(puedeRegistrarRiesgo(Rol.BRIGADISTA, 2, 2))
        assertFalse(puedeRegistrarRiesgo(Rol.ADMIN_ALBERGUE, 2, 3))
        assertFalse(puedeRegistrarRiesgo(Rol.BRIGADISTA, null, 2))
        assertFalse(puedeRegistrarRiesgo(Rol.MEDICO_TRIAGE, 2, 2))
        assertFalse(puedeRegistrarRiesgo(Rol.DIRECTOR_IPS, 2, 2))
    }

    @Test
    fun leerEntero_acepta_solo_enteros_no_negativos() {
        assertEquals(0, leerEntero("0"))
        assertEquals(42, leerEntero(" 42 "))
        assertNull(leerEntero(""))
        assertNull(leerEntero("-3"))
        assertNull(leerEntero("4.5"))
        assertNull(leerEntero("abc"))
        assertNull(leerEntero("99999999"))
        assertNull(leerEntero("2000000"))
    }

    @Test
    fun errorParteDeTotal_valida_el_par() {
        assertNull(errorParteDeTotal("10", "10", "Las ocupadas"))
        assertNull(errorParteDeTotal("10", "0", "Las ocupadas"))
        assertEquals("Las ocupadas no puede superar el total.", errorParteDeTotal("10", "11", "Las ocupadas"))
        assertTrue(errorParteDeTotal("", "1", "Las ocupadas")!!.contains("total"))
        assertTrue(errorParteDeTotal("10", "x", "Los disponibles")!!.startsWith("Los disponibles"))
    }

    @Test
    fun porcentaje_redondea_y_maneja_total_cero() {
        assertEquals(78, porcentaje(62, 80))
        assertEquals(90, porcentaje(9, 10))
        assertNull(porcentaje(0, 0))
    }

    @Test
    fun etiquetas() {
        assertEquals("Camas UCI", etiquetaTipoCama("uci"))
        assertEquals("Medicamento", etiquetaCategoria("medicamento"))
        assertEquals("Alto", etiquetaNivelFactor("alto"))
        assertEquals("Sin dato", etiquetaNivelFactor(null))
    }
}
