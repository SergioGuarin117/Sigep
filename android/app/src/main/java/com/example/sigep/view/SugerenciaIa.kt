package com.example.sigep.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sigep.model.SugerenciaIaDto
import com.example.sigep.model.Triage

private val Ambar = Color(0xFFB8741A)

/** Texto para el caso en que la IA no entrego sugerencia. */
private fun explicarAusencia(motivo: String?): String = when (motivo) {
    "no_evaluada" -> "Esta evaluación es anterior a la segunda opinión de la IA."
    "desactivada" -> "La IA está desactivada en este servidor; el nivel se calculó solo con las reglas."
    else -> "La IA no estuvo disponible al guardar esta evaluación; el nivel se calculó solo con las reglas."
}

/** Barra horizontal con relleno proporcional (fraccion de 0 a 1). */
@Composable
private fun BarraProporcion(fraccion: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.15f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraccion.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

/**
 * Segunda opinión del modelo de IA: nivel sugerido, probabilidades y los factores que más pesaron.
 * Es una ayuda para el médico, no una decisión.
 */
@Composable
fun SeccionIa(ia: SugerenciaIaDto?, nivelReglas: Triage?) {
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = BordeSuave)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Segunda opinión de la IA", color = TextoOscuro, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Pastilla("Experimental", Ambar)
    }

    if (ia == null || !ia.disponible) {
        Text(explicarAusencia(ia?.motivo ?: "no_evaluada"), color = TextoSuave, fontSize = 12.sp)
        return
    }

    val nivelIa = Triage.desdeValor(ia.nivel)
    if (ia.coincide_con_reglas == false && nivelIa != null) {
        BannerInfo(
            "La IA sugiere ${nivelIa.titulo}${nivelReglas?.let { " y las reglas ${it.titulo}" } ?: ""}. " +
                "Revisa este caso con más atención.",
            fondo = Color(0xFFFDF0DE),
            color = Ambar
        )
    } else if (ia.coincide_con_reglas == true) {
        Text("Coincide con el nivel de las reglas.", color = TextoSuave, fontSize = 12.sp)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        nivelIa?.let { EtiquetaTriage(it) }
        ia.puntaje?.let { Pastilla("Riesgo $it/100", AzulSigep) }
        ia.confianza?.let { Pastilla("Confianza $it", AzulSigep) }
    }

    Text("Probabilidad por nivel", color = TextoOscuro, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Triage.entries.forEach { t ->
        val p = (ia.probabilidades[t.valor] ?: 0.0).toFloat()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.valor.replaceFirstChar { it.uppercase() }, color = TextoSuave, fontSize = 11.sp, modifier = Modifier.width(64.dp))
            BarraProporcion(p, t.color, Modifier.weight(1f))
            Text("${Math.round(p * 100)} %", color = TextoOscuro, fontSize = 11.sp, modifier = Modifier.width(44.dp).padding(start = 6.dp))
        }
    }

    if (ia.factores.isNotEmpty()) {
        Text("Lo que más pesó", color = TextoOscuro, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        val maximo = ia.factores.maxOf { it.impacto }.coerceAtLeast(0.0001)
        ia.factores.forEach { f ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(f.descripcion, color = TextoOscuro, fontSize = 12.sp)
                BarraProporcion((f.impacto / maximo).toFloat(), nivelIa?.color ?: AzulSigep, Modifier.fillMaxWidth())
            }
        }
    }
    ia.avisos.forEach { Text("⚠ $it", color = Ambar, fontSize = 11.sp) }
    ia.version?.let { Text("Modelo $it", color = TextoSuave, fontSize = 10.sp) }
}
