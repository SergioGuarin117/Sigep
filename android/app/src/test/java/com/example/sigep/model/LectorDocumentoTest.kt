package com.example.sigep.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LectorDocumentoTest {

    @Test
    fun cedulaDigitalFrenteYReverso() {
        val d = LectorDocumento.analizar(
            """
            REPÚBLICA DE COLOMBIA
            IDENTIFICACIÓN PERSONAL
            CÉDULA DE CIUDADANÍA
            NÚMERO 1.234.567.890
            APELLIDOS
            MENDOZA RUIZ
            NOMBRES
            LUCÍA MARÍA
            FECHA DE NACIMIENTO 12-MAR-1990
            ESTATURA 1.62 G.S. RH O+ SEXO F
            """.trimIndent()
        )
        assertEquals("Lucía María", d.nombres)
        assertEquals("Mendoza Ruiz", d.apellidos)
        assertEquals("1234567890", d.documento)
        assertEquals("CC", d.tipoDocumento)
        assertEquals("O+", d.tipoSangre)
    }

    @Test
    fun numeroEnLineaSeparadaYEtiquetasConDosPuntos() {
        val d = LectorDocumento.analizar("NUMERO\n52.123.456\nApellidos: Pérez Gómez\nNombres: Juan Carlos")
        assertEquals("52123456", d.documento)
        assertEquals("Pérez Gómez", d.apellidos)
        assertEquals("Juan Carlos", d.nombres)
    }

    @Test
    fun noInventaNombresSiLaEtiquetaVieneSeguidaDeOtraEtiqueta() {
        val d = LectorDocumento.analizar("APELLIDOS\nNOMBRES\nANA SOFIA")
        assertNull(d.apellidos)
        assertEquals("Ana Sofia", d.nombres)
    }

    @Test
    fun valoresConDigitosNoSonNombres() {
        val d = LectorDocumento.analizar("NOMBRES\n12345\nAPELLIDOS\nR0DRIGUEZ 77")
        assertNull(d.nombres)
        assertNull(d.apellidos)
    }

    @Test
    fun grupoSanguineoEnVariosFormatos() {
        assertEquals("A-", LectorDocumento.analizar("G.S. RH: A -").tipoSangre)
        assertEquals("AB+", LectorDocumento.analizar("TIPO DE SANGRE AB POSITIVO").tipoSangre)
        assertEquals("O-", LectorDocumento.analizar("RH O NEGATIVO").tipoSangre)
        assertEquals("B+", LectorDocumento.analizar("GS\nB+").tipoSangre)
    }

    @Test
    fun letrasSueltasSinPistaDeSangreSeIgnoran() {
        assertNull(LectorDocumento.analizar("EL PUNTO A + B ES IMPORTANTE").tipoSangre)
    }

    @Test
    fun tipoDeDocumento() {
        assertEquals("TI", LectorDocumento.analizar("TARJETA DE IDENTIDAD\nNUIP 1.098.765.432").tipoDocumento)
        assertEquals("1098765432", LectorDocumento.analizar("TARJETA DE IDENTIDAD\nNUIP 1.098.765.432").documento)
        assertEquals("CE", LectorDocumento.analizar("CÉDULA DE EXTRANJERÍA\nNo. 987654").tipoDocumento)
        assertEquals("PA", LectorDocumento.analizar("PASAPORTE").tipoDocumento)
        assertNull(LectorDocumento.analizar("hola").tipoDocumento)
    }

    @Test
    fun prefiereElNumeroEtiquetadoSobreOtrosNumeros() {
        val d = LectorDocumento.analizar("TEL 3101234567\nNÚMERO 80.123.456\nEXPEDICIÓN 2015")
        assertEquals("80123456", d.documento)
    }

    @Test
    fun fechasYEstaturasNoSeTomanComoDocumento() {
        val d = LectorDocumento.analizar("FECHA DE NACIMIENTO 12 MAR 1990\nESTATURA 1.70")
        assertNull(d.documento)
    }

    @Test
    fun textoVacioOSinDatos() {
        assertTrue(LectorDocumento.analizar("").vacio)
        assertTrue(LectorDocumento.analizar("   \n  ").vacio)
        assertTrue(LectorDocumento.analizar("Lorem ipsum dolor sit amet").vacio)
    }

    @Test
    fun ruidoDelOcrEnLasEtiquetas() {
        val d = LectorDocumento.analizar("Apellidos\nDE LA CRUZ O'BRIEN\nNombres\nMARIA-JOSE")
        assertEquals("De La Cruz O'brien", d.apellidos)
        assertEquals("Maria-jose", d.nombres)
    }
}

/** Casos con posiciones: el OCR entrega las líneas en un orden distinto al visual. */
class LectorDocumentoPosicionTest {

    // Línea con caja: x, y, ancho, alto.
    private fun l(texto: String, x: Int, y: Int, ancho: Int = 300, alto: Int = 30) =
        LineaOcr(texto, x, y, x + ancho, y + alto)

    @Test
    fun lineasEnDesordenSeAsocianPorPosicion() {
        val d = LectorDocumento.analizar(
            listOf(
                l("MENDOZA RUIZ", 100, 140, 400, 50),   // valor de APELLIDOS
                l("NOMBRES", 100, 230, 200, 24),
                l("LUCÍA MARÍA", 100, 262, 400, 50),    // valor de NOMBRES
                l("APELLIDOS", 100, 100, 220, 24)
            )
        )
        assertEquals("Mendoza Ruiz", d.apellidos)
        assertEquals("Lucía María", d.nombres)
    }

    @Test
    fun etiquetasEnUnaColumnaYValoresEnOtra() {
        val d = LectorDocumento.analizar(
            listOf(
                l("Apellidos", 20, 100, 150, 30), l("Nombres", 20, 160, 150, 30),
                l("GÓMEZ TORRES", 260, 98, 350, 34), l("ANA SOFÍA", 260, 158, 350, 34)
            )
        )
        assertEquals("Gómez Torres", d.apellidos)
        assertEquals("Ana Sofía", d.nombres)
    }

    @Test
    fun apellidosEnDosRenglonesSeUnen() {
        val d = LectorDocumento.analizar(
            listOf(
                l("APELLIDOS", 100, 100, 220, 24),
                l("RODRÍGUEZ DE LA", 100, 134, 420, 50),
                l("CRUZ", 100, 188, 130, 50),
                l("NOMBRES", 100, 290, 200, 24),
                l("PEDRO", 100, 324, 200, 50)
            )
        )
        assertEquals("Rodríguez De La Cruz", d.apellidos)
        assertEquals("Pedro", d.nombres)
    }

    @Test
    fun noUneLaEtiquetaSiguienteNiOtrosCamposComoNombre() {
        val d = LectorDocumento.analizar(
            listOf(
                l("NOMBRES", 100, 100, 200, 24),
                l("CARLOS ANDRÉS", 100, 134, 400, 50),
                l("FECHA DE NACIMIENTO", 100, 200, 400, 24),
                l("12-MAR-1990", 100, 230, 300, 40)
            )
        )
        assertEquals("Carlos Andrés", d.nombres)
    }

    @Test
    fun toleraUnaLetraMalLeidaEnLaEtiqueta() {
        val d = LectorDocumento.analizar("APELLIDQS\nPEREZ\nN0MBRES\nJUAN")
        assertEquals("Perez", d.apellidos)
        assertEquals("Juan", d.nombres)
    }

    @Test
    fun noTomaComoNombreEncabezadosDelDocumento() {
        val d = LectorDocumento.analizar("APELLIDOS\nREPÚBLICA DE COLOMBIA\nNOMBRES\nCÉDULA DE CIUDADANÍA")
        assertNull(d.apellidos)
        assertNull(d.nombres)
    }

    @Test
    fun numeroDespuesDeLaEtiquetaAunqueVengaDesordenado() {
        val d = LectorDocumento.analizar(
            listOf(
                l("3101234567", 400, 400, 250, 30),
                l("NÚMERO", 100, 100, 150, 24),
                l("1.098.765.432", 100, 130, 300, 44)
            )
        )
        assertEquals("1098765432", d.documento)
    }

    @Test
    fun grupoSanguineoConCeroEnLugarDeO() {
        assertEquals("O+", LectorDocumento.analizar("G.S. RH 0+").tipoSangre)
        assertEquals("O-", LectorDocumento.analizar("RH: 0 -").tipoSangre)
    }
}

/** Cédula del modelo anterior: el valor va ENCIMA de su etiqueta ("GUARIN OLAYA" y luego "APELLIDOS"). */
class LectorDocumentoCedulaAnteriorTest {

    private fun l(texto: String, x: Int, y: Int, ancho: Int, alto: Int) = LineaOcr(texto, x, y, x + ancho, y + alto)

    // Posiciones tomadas de una foto real de 900 x 1600 px.
    private val foto = listOf(
        l("REPÚBLICA DE COLOMBIA", 105, 505, 405, 30),
        l("IDENTIFICACIÓN PERSONAL", 120, 535, 385, 28),
        l("CÉDULA DE CIUDADANÍA", 163, 568, 300, 26),
        l("NÚMERO", 75, 627, 80, 18),
        l("1.125.080.466", 183, 617, 228, 34),
        l("GUARIN OLAYA", 80, 657, 220, 30),
        l("APELLIDOS", 75, 710, 100, 18),
        l("SERGIO ALEJANDRO", 80, 737, 298, 30),
        l("NOMBRES", 76, 793, 92, 18),
        l("FIRMA", 260, 910, 55, 16)
    )

    @Test
    fun valorEncimaDeLaEtiqueta() {
        val d = LectorDocumento.analizar(foto)
        assertEquals("Guarin Olaya", d.apellidos)
        assertEquals("Sergio Alejandro", d.nombres)
        assertEquals("1125080466", d.documento)
        assertEquals("CC", d.tipoDocumento)
    }

    @Test
    fun elOrdenDeLasLineasNoImporta() {
        val d = LectorDocumento.analizar(foto.reversed())
        assertEquals("Guarin Olaya", d.apellidos)
        assertEquals("Sergio Alejandro", d.nombres)
    }

    @Test
    fun unaFirmaLeidaComoTextoNoSeTomaComoNombre() {
        val d = LectorDocumento.analizar(foto + l("Sue", 150, 840, 120, 60))
        assertEquals("Guarin Olaya", d.apellidos)
        assertEquals("Sergio Alejandro", d.nombres)
    }

    @Test
    fun apellidosPartidosEnDosRenglonesConLaEtiquetaDebajo() {
        val d = LectorDocumento.analizar(
            listOf(
                l("RODRÍGUEZ DE LA", 80, 600, 360, 30),
                l("CRUZ", 80, 634, 100, 30),
                l("APELLIDOS", 75, 690, 100, 18),
                l("PEDRO", 80, 720, 150, 30),
                l("NOMBRES", 76, 776, 92, 18)
            )
        )
        assertEquals("Rodríguez De La Cruz", d.apellidos)
        assertEquals("Pedro", d.nombres)
    }

    @Test
    fun laDisposicionModernaSigueFuncionando() {
        val d = LectorDocumento.analizar(
            listOf(
                l("NÚMERO 1.234.567.890", 75, 600, 360, 34),
                l("APELLIDOS", 75, 660, 100, 18),
                l("MENDOZA RUIZ", 80, 686, 300, 30),
                l("NOMBRES", 76, 740, 92, 18),
                l("LUCÍA MARÍA", 80, 766, 280, 30)
            )
        )
        assertEquals("Mendoza Ruiz", d.apellidos)
        assertEquals("Lucía María", d.nombres)
    }
}
