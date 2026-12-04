package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class ColaPendientesTest {

    /** Ejecuta una funcion suspend que nunca se suspende de verdad (el enviador de prueba responde al instante). */
    private fun <T> ejecutar(bloque: suspend () -> T): T {
        var resultado: Result<T>? = null
        bloque.startCoroutine(Continuation(EmptyCoroutineContext) { resultado = it })
        return resultado!!.getOrThrow()
    }

    private val registroDatos = DatosRegistro("Ana", "Pérez", albergueId = 3, centro = "El Pinar")
    private val evaluacionDatos = DatosEvaluacion(EvaluacionNueva(frecuencia_cardiaca = 90), false, "", false, "2026-12-03T10:00:00Z")

    private fun registro(clave: String, t: Long) = Pendiente(clave, TipoPendiente.REGISTRO, t, registro = registroDatos)
    private fun evaluacionDe(clave: String, t: Long, id: Long? = null, deClave: String? = null) =
        Pendiente(clave, TipoPendiente.EVALUACION, t, pacienteId = id, pacienteClave = deClave, evaluacion = evaluacionDatos)

    /** Enviador de prueba: responde segun el script y anota a quien intento enviar. */
    private class Guion(val respuestas: Map<String, RespuestaEnvio> = emptyMap()) : Enviador {
        val intentos = mutableListOf<Pendiente>()
        override suspend fun enviar(pendiente: Pendiente): RespuestaEnvio {
            intentos += pendiente
            return respuestas[pendiente.clave] ?: RespuestaEnvio.Enviado(if (pendiente.tipo == TipoPendiente.REGISTRO) 100L else null)
        }
    }

    @Test
    fun `ids locales son negativos estables y distintos`() {
        val a = idLocal("3f2504e0-4f89-41d3-9a0c-0305e82c3301")
        assertTrue(a < 0)
        assertEquals(a, idLocal("3f2504e0-4f89-41d3-9a0c-0305e82c3301"))
        assertNotEquals(a, idLocal("9b2504e0-4f89-41d3-9a0c-0305e82c3302"))
        assertTrue(idLocal("") < 0)
        assertTrue(esIdLocal(a))
        assertFalse(esIdLocal(15))
    }

    @Test
    fun `texto de pendientes y rechazados`() {
        assertEquals("", textoPendientes(emptyList()))
        val cola = listOf(registro("a", 1), registro("b", 2), evaluacionDe("c", 3, id = 9))
        assertEquals("2 registros y 1 evaluación sin enviar", textoPendientes(cola))
        assertEquals("1 registro sin enviar", textoPendientes(listOf(registro("a", 1))))
        assertEquals("2 evaluaciones sin enviar", textoPendientes(listOf(evaluacionDe("a", 1, 1), evaluacionDe("b", 2, 1))))
        val conRechazo = cola + registro("d", 4).copy(estado = EstadoPendiente.RECHAZADO, motivo = "x")
        assertEquals("2 registros y 1 evaluación sin enviar", textoPendientes(conRechazo))
        assertEquals("1 envío rechazado", textoRechazados(conRechazo))
        assertEquals("", textoRechazados(cola))
    }

    @Test
    fun `se envia todo en orden de creacion aunque la lista llegue desordenada`() {
        val guion = Guion()
        val r = ejecutar { procesarCola(listOf(evaluacionDe("e", 30, id = 7), registro("r", 10), evaluacionDe("f", 20, id = 7)), guion) }
        assertEquals(listOf("r", "f", "e"), guion.intentos.map { it.clave })
        assertTrue(r.cola.isEmpty())
        assertEquals(3, r.enviados)
        assertEquals(0, r.rechazados)
        assertNull(r.detenidoPor)
    }

    @Test
    fun `la evaluacion de un paciente en cola se envia con su id real`() {
        val guion = Guion(mapOf("r" to RespuestaEnvio.Enviado(55L)))
        val r = ejecutar { procesarCola(listOf(registro("r", 1), evaluacionDe("e", 2, deClave = "r")), guion) }
        assertEquals(55L, guion.intentos[1].pacienteId)
        assertTrue(r.cola.isEmpty())
    }

    @Test
    fun `sin conexion se detiene y conserva el resto`() {
        val guion = Guion(mapOf("b" to RespuestaEnvio.SinConexion))
        val cola = listOf(registro("a", 1), registro("b", 2), registro("c", 3))
        val r = ejecutar { procesarCola(cola, guion) }
        assertEquals(listOf("a", "b"), guion.intentos.map { it.clave })
        assertEquals(listOf("b", "c"), r.cola.map { it.clave })
        assertTrue(r.cola.all { it.estado == EstadoPendiente.EN_COLA && it.intentos == 0 })
        assertEquals(1, r.enviados)
        assertEquals(Detencion.SIN_CONEXION, r.detenidoPor)
    }

    @Test
    fun `sin sesion se detiene`() {
        val r = ejecutar { procesarCola(listOf(registro("a", 1), registro("b", 2)), Guion(mapOf("a" to RespuestaEnvio.SinSesion))) }
        assertEquals(2, r.cola.size)
        assertEquals(Detencion.SIN_SESION, r.detenidoPor)
    }

    @Test
    fun `un rechazo definitivo se marca y la cola sigue`() {
        val guion = Guion(mapOf("a" to RespuestaEnvio.Rechazado("Ya existe un paciente con ese documento")))
        val r = ejecutar { procesarCola(listOf(registro("a", 1), registro("b", 2)), guion) }
        assertEquals(listOf("a", "b"), guion.intentos.map { it.clave })
        assertEquals(1, r.enviados)
        assertEquals(1, r.rechazados)
        val a = r.cola.single()
        assertEquals("a", a.clave)
        assertEquals(EstadoPendiente.RECHAZADO, a.estado)
        assertEquals("Ya existe un paciente con ese documento", a.motivo)
        assertNull(r.detenidoPor)
    }

    @Test
    fun `si el registro es rechazado su evaluacion tambien y no se intenta enviar`() {
        val guion = Guion(mapOf("r" to RespuestaEnvio.Rechazado("duplicado")))
        val r = ejecutar { procesarCola(listOf(registro("r", 1), evaluacionDe("e", 2, deClave = "r")), guion) }
        assertEquals(listOf("r"), guion.intentos.map { it.clave })
        assertEquals(2, r.cola.size)
        assertTrue(r.cola.all { it.estado == EstadoPendiente.RECHAZADO })
        assertEquals(2, r.rechazados)
    }

    @Test
    fun `lo ya rechazado no se reenvia`() {
        val guion = Guion()
        val cola = listOf(registro("a", 1).copy(estado = EstadoPendiente.RECHAZADO, motivo = "x"), registro("b", 2))
        ejecutar { procesarCola(cola, guion) }
        assertEquals(listOf("b"), guion.intentos.map { it.clave })
    }

    @Test
    fun `si el registro salio y la evaluacion no, queda apuntando al paciente real`() {
        val guion = Guion(mapOf("r" to RespuestaEnvio.Enviado(77L), "e" to RespuestaEnvio.SinConexion))
        val r = ejecutar { procesarCola(listOf(registro("r", 1), evaluacionDe("e", 2, deClave = "r")), guion) }
        val e = r.cola.single()
        assertEquals("e", e.clave)
        assertEquals(77L, e.pacienteId)
        assertEquals(1, r.enviados)
    }

    @Test
    fun `errores del servidor reintentan y al quinto se rechaza para no bloquear`() {
        var cola = listOf(registro("a", 1), registro("b", 2))
        val guion = Guion(mapOf("a" to RespuestaEnvio.ErrorServidor(500)))
        repeat(MAXIMO_ERRORES_SERVIDOR - 1) { i ->
            val r = ejecutar { procesarCola(cola, guion) }
            assertEquals(Detencion.SIN_CONEXION, r.detenidoPor)
            assertEquals(i + 1, r.cola.first { it.clave == "a" }.intentos)
            assertEquals(EstadoPendiente.EN_COLA, r.cola.first { it.clave == "a" }.estado)
            cola = r.cola
        }
        val ultimo = ejecutar { procesarCola(cola, guion) }
        val a = ultimo.cola.single()
        assertEquals("a", a.clave)
        assertEquals(EstadoPendiente.RECHAZADO, a.estado)
        assertTrue(a.motivo!!.contains("500"))
        assertEquals(1, ultimo.enviados) // "b" salio en la misma pasada
        assertNull(ultimo.detenidoPor)
    }

    @Test
    fun `descartar un registro quita tambien sus evaluaciones`() {
        val cola = listOf(registro("r", 1), evaluacionDe("e", 2, deClave = "r"), registro("otro", 3), evaluacionDe("x", 4, id = 9))
        assertEquals(listOf("otro", "x"), descartar(cola, "r").map { it.clave })
        assertEquals(listOf("r", "e", "otro"), descartar(cola, "x").map { it.clave })
        assertEquals(cola, descartar(cola, "no-existe"))
    }

    @Test
    fun `evaluaciones de un paciente real o en cola`() {
        val cola = listOf(registro("r", 1), evaluacionDe("e1", 2, deClave = "r"), evaluacionDe("e2", 3, id = 9))
        assertEquals(listOf("e1"), evaluacionesDe(cola, idLocal("r")).map { it.clave })
        assertEquals(listOf("e2"), evaluacionesDe(cola, 9).map { it.clave })
        assertTrue(evaluacionesDe(cola, 10).isEmpty())
    }

    @Test
    fun `reenlazar solo toca las evaluaciones de ese registro`() {
        val cola = listOf(evaluacionDe("e1", 2, deClave = "r"), evaluacionDe("e2", 3, deClave = "s"), registro("r", 1))
        val nueva = reenlazar(cola, "r", 42)
        assertEquals(42L, nueva[0].pacienteId)
        assertNull(nueva[1].pacienteId)
        assertEquals(registro("r", 1), nueva[2])
    }

    @Test
    fun `codigos HTTP reintentables`() {
        for (c in listOf(408, 425, 429, 500, 502, 503, 504)) assertTrue("$c", esReintentable(c))
        for (c in listOf(200, 400, 401, 403, 404, 409, 422)) assertFalse("$c", esReintentable(c))
    }

    @Test
    fun `fecha ISO en UTC`() {
        assertEquals("1970-01-01T00:00:00Z", fechaIsoUtc(0))
        assertEquals("2026-12-03T15:30:05Z", fechaIsoUtc(1796311805000L))
    }

    @Test
    fun `mensajes tras enviar`() {
        assertEquals("Se enviaron 1 pendiente.", mensajeDeEnvio(1, 0, null, false))
        assertEquals("Se enviaron 3 pendientes.", mensajeDeEnvio(3, 0, Detencion.SIN_CONEXION, false))
        assertEquals("Se enviaron 2 pendientes. 1 fue rechazado: revísalos.", mensajeDeEnvio(2, 1, null, false))
        assertEquals("Se enviaron 2 pendientes. 2 fueron rechazados: revísalos.", mensajeDeEnvio(2, 2, null, false))
        assertEquals("1 envío fue rechazado: revísalo.", mensajeDeEnvio(0, 1, null, false))
        assertEquals("Tu sesión expiró. Inicia sesión de nuevo para enviar lo pendiente.", mensajeDeEnvio(1, 0, Detencion.SIN_SESION, false))
        assertNull(mensajeDeEnvio(0, 0, Detencion.SIN_CONEXION, false))
        assertEquals("Sin conexión con el servidor. Se intentará de nuevo.", mensajeDeEnvio(0, 0, Detencion.SIN_CONEXION, true))
        assertNull(mensajeDeEnvio(0, 0, null, true))
    }

    @Test
    fun `la cola se guarda y se lee igual con Gson`() {
        val gson = com.google.gson.Gson()
        val cola = listOf(
            registro("r", 1).copy(motivo = null),
            evaluacionDe("e", 2, deClave = "r").copy(intentos = 2),
            evaluacionDe("x", 3, id = 9).copy(estado = EstadoPendiente.RECHAZADO, motivo = "El caso está cerrado")
        )
        val tipo = object : com.google.gson.reflect.TypeToken<List<Pendiente>>() {}.type
        val leida: List<Pendiente> = gson.fromJson(gson.toJson(cola), tipo)
        assertEquals(cola, leida)
        assertEquals(EvaluacionNueva(frecuencia_cardiaca = 90), leida[1].evaluacion!!.signos)
    }
}
