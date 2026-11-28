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
