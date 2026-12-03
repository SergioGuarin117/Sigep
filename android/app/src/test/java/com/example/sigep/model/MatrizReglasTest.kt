package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrizReglasTest {

    @Test
    fun quien_ve_y_quien_decide() {
        assertTrue(puedeVerMatriz(Rol.COORDINADOR_MUNICIPAL))
        assertTrue(puedeVerMatriz(Rol.MEDICO_TRIAGE))
        assertTrue(puedeVerMatriz(Rol.DIRECTOR_IPS))
        assertFalse(puedeVerMatriz(Rol.BRIGADISTA))
        assertFalse(puedeVerMatriz(Rol.ADMIN_ALBERGUE))
        assertTrue(puedeDecidirRecomendaciones(Rol.COORDINADOR_MUNICIPAL))
        assertFalse(puedeDecidirRecomendaciones(Rol.MEDICO_TRIAGE))
        assertFalse(puedeDecidirRecomendaciones(Rol.DIRECTOR_IPS))
    }

    @Test
    fun estados_desde_la_api() {
        assertEquals(EstadoRecurso.DEFICIT, EstadoRecurso.desdeValor("deficit"))
        assertEquals(EstadoRecurso.SIN_DATOS, EstadoRecurso.desdeValor("otra"))
        assertEquals(EstadoRecurso.SIN_DATOS, EstadoRecurso.desdeValor(null))
        assertTrue(EstadoRecurso.DEFICIT.gravedad > EstadoRecurso.AJUSTADO.gravedad)
        assertEquals(EstadoRecomendacion.APROBADA, EstadoRecomendacion.desdeValor("aprobada"))
        assertEquals(EstadoRecomendacion.SUGERIDA, EstadoRecomendacion.desdeValor(null))
    }

    @Test
    fun transiciones_como_en_el_servidor() {
        assertEquals(listOf(EstadoRecomendacion.APROBADA, EstadoRecomendacion.RECHAZADA), decisionesPosibles(EstadoRecomendacion.SUGERIDA))
        assertEquals(listOf(EstadoRecomendacion.EJECUTADA, EstadoRecomendacion.RECHAZADA), decisionesPosibles(EstadoRecomendacion.APROBADA))
        assertTrue(decisionesPosibles(EstadoRecomendacion.EJECUTADA).isEmpty())
        assertTrue(decisionesPosibles(EstadoRecomendacion.RECHAZADA).isEmpty())
        assertEquals("Aprobar", accionDecision(EstadoRecomendacion.APROBADA))
        assertEquals("Marcar ejecutada", accionDecision(EstadoRecomendacion.EJECUTADA))
    }

    @Test
    fun frases_de_recomendacion() {
        assertEquals(
            "Reservar 3 × Camas UCI en Hospital Central para pacientes de Centro Norte",
            textoRecomendacion("cama", "Camas UCI", 3, "Hospital Central", "Centro Norte")
        )
        assertEquals(
            "Enviar 60 × Suero oral de Hospital Central a Centro Norte",
            textoRecomendacion("medicamento", "Suero oral", 60, "Hospital Central", "Centro Norte")
        )
        assertEquals("Enviar 0 × recurso de el origen a el destino", textoRecomendacion(null, null, null, " ", null))
        assertEquals("Camas", etiquetaTipoRecurso("cama"))
        assertEquals("Recurso", etiquetaTipoRecurso("otro"))
    }

    @Test
    fun distancias_legibles() {
        assertEquals("850 m", textoDistancia(850))
        assertEquals("2,5 km", textoDistancia(2500))
        assertEquals("1,0 km", textoDistancia(1000))
        assertNull(textoDistancia(null))
        assertNull(textoDistancia(-4))
    }

    @Test
    fun mensajes_de_generacion() {
        assertEquals("No hay faltantes: la red cubre la demanda actual.", resumenGeneracion(0, 0))
        assertEquals("No hay excedentes para cubrir 2 faltante(s).", resumenGeneracion(0, 2))
        assertEquals("3 recomendación(es) generada(s).", resumenGeneracion(3, 0))
        assertEquals("3 recomendación(es) generada(s); 1 faltante(s) sin cubrir.", resumenGeneracion(3, 1))
        assertEquals("Camas UCI · Centro Norte: faltan 2", textoSinCubrir("Camas UCI", "Centro Norte", 2))
    }

    @Test
    fun orden_de_recomendaciones() {
        val ordenadas = EstadoRecomendacion.entries.sortedBy { ordenRecomendacion(it) }
        assertEquals(
            listOf(EstadoRecomendacion.SUGERIDA, EstadoRecomendacion.APROBADA, EstadoRecomendacion.EJECUTADA, EstadoRecomendacion.RECHAZADA),
            ordenadas
        )
    }

    @Test
    fun proyeccion_sin_puntos_o_con_uno() {
        assertTrue(proyectarPuntos(emptyList(), 300f, 200f, 20f).isEmpty())
        val uno = proyectarPuntos(listOf(4.6 to -74.0), 300f, 200f, 20f)
        assertEquals(PuntoMapa(150f, 100f), uno[0])
    }

    @Test
    fun proyeccion_mantiene_el_norte_arriba_y_el_este_a_la_derecha() {
        val p = proyectarPuntos(listOf(4.60 to -74.10, 4.62 to -74.06), 400f, 300f, 20f)
        val (suroeste, norteste) = p
        assertTrue(norteste.y < suroeste.y)
        assertTrue(norteste.x > suroeste.x)
        // Todo cae dentro del lienzo, respetando el margen.
        p.forEach {
            assertTrue(it.x in 20f..380f)
            assertTrue(it.y in 20f..280f)
        }
    }

    @Test
    fun proyeccion_con_misma_latitud_centra_en_vertical() {
        val p = proyectarPuntos(listOf(4.6 to -74.10, 4.6 to -74.00), 400f, 300f, 20f)
        assertEquals(150f, p[0].y, 0.01f)
        assertEquals(150f, p[1].y, 0.01f)
        assertEquals(20f, p[0].x, 0.01f)
        assertEquals(380f, p[1].x, 0.01f)
    }
}
