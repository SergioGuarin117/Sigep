package com.example.sigep.model

const val UBICACION_MUNICIPIO = "Todo el municipio"

/** Convierte la alerta de la API en la que usa la interfaz (con valores seguros si falta algun dato). */
fun AlertaDto.aModelo(): Alerta = Alerta(
    id = id,
    nivel = NivelAlerta.desdeValor(nivel),
    titulo = titulo.orEmpty().ifBlank { "Alerta sin título" },
    ubicacion = albergue?.takeIf { it.isNotBlank() } ?: UBICACION_MUNICIPIO,
    creadaEn = milisDesdeIso(creada_en) ?: System.currentTimeMillis(),
    estado = EstadoAlerta.desdeValor(estado),
    albergueId = albergue_id,
    deIa = origen == "ia",
    sindrome = sindrome,
    casos = casos_detectados ?: 0,
    riesgoIa = riesgo_ia,
    motivos = detalle?.motivos.orEmpty(),
    descripcion = detalle?.descripcion?.takeIf { it.isNotBlank() },
    historial = detalle?.historial.orEmpty()
        .filter { it.estado != null }
        .map { EntradaHistorial(EstadoAlerta.desdeValor(it.estado), milisDesdeIso(it.en), it.nota) }
        .asReversed()
)
