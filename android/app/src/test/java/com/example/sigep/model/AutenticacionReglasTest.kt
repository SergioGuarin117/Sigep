package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AutenticacionReglasTest {

    @Test
    fun contrasena_de_6_a_72_bytes_es_valida() {
        assertNull(AutenticacionReglas.errorContrasena("123456"))
        assertNull(AutenticacionReglas.errorContrasena("x".repeat(72)))
    }

    @Test
    fun contrasena_corta_se_rechaza() {
        assertNotNull(AutenticacionReglas.errorContrasena(""))
        assertNotNull(AutenticacionReglas.errorContrasena("12345"))
    }

    @Test
    fun contrasena_larga_cuenta_bytes_no_letras() {
        assertNotNull(AutenticacionReglas.errorContrasena("x".repeat(73)))
        // 37 'ñ' son 37 letras pero 74 bytes en UTF-8: el backend las rechaza, la app tambien.
        assertNotNull(AutenticacionReglas.errorContrasena("ñ".repeat(37)))
        assertNull(AutenticacionReglas.errorContrasena("ñ".repeat(36)))
    }

    @Test
    fun retry_after_valido_se_respeta() {
        assertEquals(120, AutenticacionReglas.segundosDeEspera("120"))
        assertEquals(30, AutenticacionReglas.segundosDeEspera(" 30 "))
    }

    @Test
    fun retry_after_ausente_o_invalido_usa_el_valor_por_defecto() {
        val porDefecto = AutenticacionReglas.ESPERA_POR_DEFECTO_SEG
        assertEquals(porDefecto, AutenticacionReglas.segundosDeEspera(null))
        assertEquals(porDefecto, AutenticacionReglas.segundosDeEspera(""))
        assertEquals(porDefecto, AutenticacionReglas.segundosDeEspera("0"))
        assertEquals(porDefecto, AutenticacionReglas.segundosDeEspera("-5"))
        assertEquals(porDefecto, AutenticacionReglas.segundosDeEspera("Wed, 21 Oct 2026 07:28:00 GMT"))
    }

    @Test
    fun retry_after_enorme_se_acota_a_un_dia() {
        assertEquals(86_400, AutenticacionReglas.segundosDeEspera("999999999"))
    }

    @Test
    fun textos_de_espera_redondean_hacia_arriba() {
        assertEquals("1 segundo", AutenticacionReglas.textoEspera(1))
        assertEquals("45 segundos", AutenticacionReglas.textoEspera(45))
        assertEquals("1 minuto", AutenticacionReglas.textoEspera(60))
        assertEquals("2 minutos", AutenticacionReglas.textoEspera(61))
        assertEquals("15 minutos", AutenticacionReglas.textoEspera(900))
        assertEquals("1 hora", AutenticacionReglas.textoEspera(3600))
        assertEquals("2 horas", AutenticacionReglas.textoEspera(3601))
        assertEquals("1 segundo", AutenticacionReglas.textoEspera(0))
    }

    @Test
    fun mensaje_de_bloqueo_incluye_la_espera() {
        assertEquals(
            "Demasiados intentos. Espera 15 minutos e inténtalo de nuevo.",
            AutenticacionReglas.mensajeBloqueo(900)
        )
    }

    @Test
    fun rol_desconocido_cae_en_el_de_menor_privilegio() {
        assertEquals(Rol.BRIGADISTA, Rol.desdeValor(null))
        assertEquals(Rol.BRIGADISTA, Rol.desdeValor("superadmin"))
        assertEquals(Rol.BRIGADISTA, Rol.desdeValor("COORDINADOR_MUNICIPAL"))
        assertEquals(Rol.COORDINADOR_MUNICIPAL, Rol.desdeValor("coordinador_municipal"))
        assertEquals(Rol.entries.size, Rol.entries.map { it.valor }.toSet().size)
    }
}
