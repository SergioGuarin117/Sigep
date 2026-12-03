package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportesReglasTest {

    private val resumen = ResumenReporteRespuesta(
        alcance = "red",
        periodo = PeriodoReporteDto("2026-11-27", "2026-12-03", 7, "America/Bogota"),
        casos = CasosReporteDto(
            registrados = 40, activos = 31, cerrados = 9, nuevos_24h = 5, sin_evaluacion = 3,
            en_periodo = 12, requieren_traslado = 2,
            por_dia = listOf(DiaCasosDto("2026-12-02", 4), DiaCasosDto("2026-12-03", 8))
        ),
        triage_activos = TriageActivosDto(verde = 20, amarillo = 8, rojo = 2, negro = 0, sin_nivel = 1),
        sindromes_activos = SindromesActivosDto(febril = 7, gastrointestinal = 9, respiratorio = 5, trauma = 3, otro = 7),
        alertas = AlertasReporteDto(AlertasActivasDto(critica = 1, alta = 2, moderada = 0), resueltas = 4)
    )

    @Test
    fun `permisos de reportes por rol`() {
        assertTrue(puedeVerReportes(Rol.COORDINADOR_MUNICIPAL))
        assertTrue(puedeVerReportes(Rol.ADMIN_ALBERGUE))
        assertTrue(puedeVerReportes(Rol.DIRECTOR_IPS))
        assertFalse(puedeVerReportes(Rol.BRIGADISTA))
        assertFalse(puedeVerReportes(Rol.MEDICO_TRIAGE))
        assertEquals(listOf(ConjuntoReporte.CASOS, ConjuntoReporte.ALERTAS), conjuntosExportables(Rol.COORDINADOR_MUNICIPAL))
        assertEquals(listOf(ConjuntoReporte.CASOS, ConjuntoReporte.ALERTAS), conjuntosExportables(Rol.ADMIN_ALBERGUE))
        assertEquals(listOf(ConjuntoReporte.ALERTAS), conjuntosExportables(Rol.DIRECTOR_IPS))
        assertTrue(conjuntosExportables(Rol.BRIGADISTA).isEmpty())
        assertTrue(conjuntosExportables(Rol.MEDICO_TRIAGE).isEmpty())
    }

    @Test
    fun `el nombre del archivo es seguro`() {
        assertEquals("sigep-casos-2026-12-03.csv", nombreArchivoReporte("casos", "csv", "2026-12-03"))
        assertEquals("sigep-informe-de-situacion-2026-12-03.pdf", nombreArchivoReporte("Informe de situación", "pdf", "2026-12-03"))
        assertEquals("sigep-x-y-2026-12-03.json", nombreArchivoReporte("../x/y", "json", "2026-12-03"))
    }

    @Test
    fun `dia de la semana y letra`() {
        assertEquals(1, diaSemana("2026-12-01"))   // martes
        assertEquals(3, diaSemana("2026-12-03"))   // jueves
        assertEquals(6, diaSemana("2026-11-29"))   // domingo
        assertEquals(0, diaSemana("2024-02-26"))   // lunes (año bisiesto)
        assertEquals(2, diaSemana("2024-02-28"))   // miercoles
        assertEquals(3, diaSemana("2024-02-29"))   // jueves
        assertEquals("J", inicialDia("2026-12-03"))
        assertEquals("D", inicialDia("2026-11-29"))
        assertEquals("", inicialDia("basura"))
        assertEquals(null, diaSemana(null))
        assertEquals(null, diaSemana("2026-13-01"))
    }

    @Test
    fun `fecha corta en espanol`() {
        assertEquals("3 dic", fechaCorta("2026-12-03"))
        assertEquals("27 nov", fechaCorta("2026-11-27T05:00:00Z"))
        assertEquals("—", fechaCorta(null))
        assertEquals("ayer", fechaCorta("ayer"))
    }

    @Test
    fun `altura de barra y porcentaje`() {
        assertEquals(6f, alturaBarra(0, 10), 0.001f)
        assertEquals(96f, alturaBarra(10, 10), 0.001f)
        assertEquals(6f, alturaBarra(0, 0), 0.001f)
        assertEquals(6f, alturaBarra(-3, 5), 0.001f)
        assertEquals(0, porcentajeDe(5, 0))
        assertEquals(33, porcentajeDe(1, 3))
        assertEquals(67, porcentajeDe(2, 3))
        assertEquals(100, porcentajeDe(9, 3))
        assertEquals(0, porcentajeDe(-1, 3))
    }

    @Test
    fun `el informe resume pacientes triage sindromes y alertas`() {
        val texto = textoInforme(lineasInforme(resumen, "3 dic 2026 · 10:00"))
        assertTrue(texto.startsWith("SIGEP · Resumen de situación\nSan Miguel · Inundación"))
        assertTrue(texto.contains("Alcance: Toda la red de albergues"))
        assertTrue(texto.contains("Período: 27 nov – 3 dic (7 días)"))
        assertTrue(texto.contains("- Registrados: 40 (activos 31, dados de alta 9)"))
        assertTrue(texto.contains("- Rojo 2 · Amarillo 8 · Verde 20 · Negro 0 · Sin nivel 1"))
        assertTrue(texto.contains("- Diarreico agudo: 9"))
        assertTrue(texto.contains("- Activas: 3 (Crítica 1, Alta 2, Moderada 0)"))
        assertTrue(texto.contains("- Resueltas: 4"))
        assertTrue(texto.contains("CASOS NUEVOS POR DÍA\n- 2 dic: 4\n- 3 dic: 8"))
        assertTrue(texto.endsWith("Este informe no incluye nombres ni documentos de pacientes."))
    }

    @Test
    fun `el informe puede omitir la lista por dia`() {
        val texto = textoInforme(lineasInforme(resumen, "hoy", incluirDias = false))
        assertFalse(texto.contains("CASOS NUEVOS POR DÍA"))
        assertFalse(texto.contains("- 2 dic: 4"))
        assertTrue(texto.contains("- Resueltas: 4"))
    }

    @Test
    fun `el informe tolera una respuesta incompleta`() {
        val texto = textoInforme(lineasInforme(ResumenReporteRespuesta(alcance = "albergue"), "hoy"))
        assertTrue(texto.contains("Alcance: Solo tu albergue"))
        assertTrue(texto.contains("- Registrados: 0 (activos 0, dados de alta 0)"))
        assertTrue(texto.contains("- Activas: 0 (Crítica 0, Alta 0, Moderada 0)"))
        assertFalse(texto.contains("CASOS NUEVOS POR DÍA"))
        assertFalse(texto.contains("Período"))
    }

    @Test
    fun `paginar respeta la altura y no deja titulos huerfanos`() {
        val lineas = lineasInforme(resumen, "hoy")
        for (alto in listOf(60f, 90f, 150f, 200f, 333f, 500f, 726f)) {
            val paginas = paginar(lineas, alto)
            assertEquals("alto=$alto", lineas, paginas.flatten())
            assertTrue("alto=$alto", paginas.all { it.isNotEmpty() && (it.size == 1 || alturaDe(it) <= alto) })
            assertTrue("alto=$alto", paginas.none { it.last().tipo == TipoLinea.SECCION })
        }
        assertEquals(1, paginar(lineas, 5000f).size)
        assertTrue(paginar(emptyList(), 500f).isEmpty())
    }

    @Test
    fun `el informe completo cabe en pocas paginas A4`() {
        val paginas = paginar(lineasInforme(resumen, "hoy", incluirDias = false), 726f)
        assertEquals(1, paginas.size)
    }
}
