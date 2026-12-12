package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbergueReglasTest {

    private fun valido(r: ResultadoAlbergueNuevo): AlbergueNuevo {
        assertTrue("se esperaba un cuerpo valido: $r", r is ResultadoAlbergueNuevo.Valido)
        return (r as ResultadoAlbergueNuevo.Valido).cuerpo
    }

    private fun mensaje(r: ResultadoAlbergueNuevo): String {
        assertTrue("se esperaba un error: $r", r is ResultadoAlbergueNuevo.Invalido)
        return (r as ResultadoAlbergueNuevo.Invalido).mensaje
    }

    @Test
    fun solo_el_coordinador_crea_albergues() {
        assertTrue(puedeCrearAlbergue(Rol.COORDINADOR_MUNICIPAL))
        assertFalse(puedeCrearAlbergue(Rol.ADMIN_ALBERGUE))
        assertFalse(puedeCrearAlbergue(Rol.BRIGADISTA))
        assertFalse(puedeCrearAlbergue(Rol.DIRECTOR_IPS))
        assertFalse(puedeCrearAlbergue(Rol.MEDICO_TRIAGE))
    }

    @Test
    fun cuerpo_minimo_solo_con_nombre_y_capacidad() {
        val c = valido(validarAlbergueNuevo("  Coliseo  ", "  ", "150", "", ""))
        assertEquals("Coliseo", c.nombre)
        assertNull(c.direccion)
        assertEquals(150, c.capacidad_personas)
        assertNull(c.latitud)
        assertNull(c.longitud)
    }

    @Test
    fun cuerpo_completo_con_ubicacion() {
        val c = valido(validarAlbergueNuevo("Escuela Rural", " Vereda El Sol ", "0", "4.65", "-74.08"))
        assertEquals("Vereda El Sol", c.direccion)
        assertEquals(0, c.capacidad_personas)
        assertEquals(4.65, c.latitud!!, 1e-9)
        assertEquals(-74.08, c.longitud!!, 1e-9)
    }

    @Test
    fun acepta_coma_decimal() {
        val c = valido(validarAlbergueNuevo("A", "", "10", "4,65", "-74,08"))
        assertEquals(4.65, c.latitud!!, 1e-9)
        assertEquals(-74.08, c.longitud!!, 1e-9)
    }

    @Test
    fun el_nombre_es_obligatorio_y_tiene_tope() {
        assertEquals("Escribe el nombre del albergue.", mensaje(validarAlbergueNuevo("   ", "", "10", "", "")))
        assertTrue(valido(validarAlbergueNuevo("a".repeat(120), "", "10", "", "")).nombre.length == 120)
        assertTrue(mensaje(validarAlbergueNuevo("a".repeat(121), "", "10", "", "")).contains("120"))
    }

    @Test
    fun la_direccion_tiene_tope() {
        assertTrue(valido(validarAlbergueNuevo("A", "d".repeat(255), "10", "", "")).direccion!!.length == 255)
        assertTrue(mensaje(validarAlbergueNuevo("A", "d".repeat(256), "10", "", "")).contains("255"))
    }

    @Test
    fun la_capacidad_debe_ser_entero_no_negativo() {
        for (malo in listOf("", "  ", "-5", "10.5", "diez", "1e3", "99999999999")) {
            assertTrue("capacidad '$malo'", mensaje(validarAlbergueNuevo("A", "", malo, "", "")).contains("capacidad"))
        }
    }

    @Test
    fun latitud_y_longitud_van_juntas() {
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "4.65", "")).contains("juntas"))
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "", "-74.08")).contains("juntas"))
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "  ", "-74.08")).contains("juntas"))
    }

    @Test
    fun las_coordenadas_respetan_su_rango() {
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "90.5", "10")).contains("latitud"))
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "-91", "10")).contains("latitud"))
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "10", "180.1")).contains("longitud"))
        assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", "10", "-181")).contains("longitud"))
        // Los extremos validos pasan.
        assertEquals(90.0, valido(validarAlbergueNuevo("A", "", "10", "90", "180")).latitud!!, 0.0)
        assertEquals(-180.0, valido(validarAlbergueNuevo("A", "", "10", "-90", "-180")).longitud!!, 0.0)
    }

    @Test
    fun coordenadas_con_texto_o_formato_raro_se_rechazan() {
        for (malo in listOf("abc", "4.6.5", "1e2", "NaN", "Infinity", "+4", "4.", ".5", "--4")) {
            assertNull("coordenada '$malo'", leerCoordenada(malo))
            assertTrue(mensaje(validarAlbergueNuevo("A", "", "10", malo, "10")).contains("latitud"))
        }
    }

    @Test
    fun leer_coordenada_acepta_formatos_normales() {
        assertEquals(4.0, leerCoordenada("4")!!, 0.0)
        assertEquals(-4.5, leerCoordenada(" -4,5 ")!!, 0.0)
        assertEquals(0.0, leerCoordenada("0")!!, 0.0)
    }
}
