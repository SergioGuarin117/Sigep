"""Servicio de IA de SIGEP (FastAPI). Se ejecuta con:  uvicorn app.main:app --port 8000"""
from contextlib import asynccontextmanager

from fastapi import FastAPI

from . import brotes, modelo, recursos
from .esquemas import EntradaBrotes, EntradaRecursos, EntradaTriage, SalidaBrotes, SalidaRecursos, SalidaTriage


@asynccontextmanager
async def ciclo_de_vida(_app: FastAPI):
    modelo.cargar()  # el modelo se carga una vez al arrancar
    yield


app = FastAPI(title="SIGEP - Servicio de IA", version="0.3.0", lifespan=ciclo_de_vida)


@app.get("/health")
def salud():
    return {"estado": "ok", "modelo": modelo.VERSION, "metricas": modelo.metricas(), "brotes": brotes.VERSION, "recursos": recursos.VERSION}


@app.post("/triage/predecir", response_model=SalidaTriage)
def predecir_triage(entrada: EntradaTriage):
    """Sugiere un nivel de triage y explica qué variables pesaron. No reemplaza al médico."""
    return modelo.predecir(entrada.model_dump())


@app.post("/brotes/detectar", response_model=SalidaBrotes)
def detectar_brotes(entrada: EntradaBrotes):
    """Busca exceso de casos por albergue y síndrome (y agrupación espacial). Recibe solo conteos, nunca personas."""
    return brotes.detectar([a.model_dump() for a in entrada.albergues], entrada.dias)


@app.post("/recursos/recomendar", response_model=SalidaRecursos)
def recomendar_recursos(entrada: EntradaRecursos):
    """Reparte excedentes hacia faltantes (más cercano primero, mayor prioridad primero). Solo cifras por centro."""
    return recursos.recomendar(
        [n.model_dump() for n in entrada.necesidades],
        [e.model_dump() for e in entrada.excedentes],
        [d.model_dump() for d in entrada.distancias],
    )
