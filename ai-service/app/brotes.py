"""Deteccion de brotes: exceso de casos en un albergue frente a su propia linea base,
reforzado por la cercania espacial con otros albergues (los vecinos los calcula PostGIS en el backend).

Es estadistica simple y explicable, sin datos personales:
  * Por albergue y sindrome infeccioso, se compara la ventana reciente (ultimos `dias` dias) con la
    linea base (los dias anteriores) usando la cola de una distribucion de Poisson.
  * Una tasa de ataque alta o varios albergues vecinos con senal del mismo sindrome suben el nivel.
No es un diagnostico: genera alertas para que el personal de vigilancia las revise.
"""
from __future__ import annotations

import math
from typing import Iterable, Optional

VERSION = "brotes-1.0"

# Solo sindromes que pueden formar brotes infecciosos (trauma y otro no se vigilan).
SINDROMES_VIGILADOS = ("febril", "gastrointestinal", "respiratorio")
ETIQUETA = {"febril": "febril", "gastrointestinal": "gastrointestinal", "respiratorio": "respiratorio"}

NIVELES = ("moderada", "alta", "critica")  # de menor a mayor gravedad

# Un caso nuevo es un paciente que consulta por primera vez por ese sindrome.
MIN_CASOS = 3  # por debajo de esto no se alerta aunque el p-valor sea pequeno
TASA_MINIMA_DIA = 0.1  # evita que una linea base en cero vuelva "raro" cualquier caso
PRIOR_CASOS, PRIOR_DIAS = 0.5, 7  # suavizado de la tasa base (como si se hubieran visto 0.5 casos en 7 dias)
UMBRALES = (  # (nivel, p-valor maximo, casos minimos), de mayor a menor gravedad
    ("critica", 0.001, 8),
    ("alta", 0.01, 5),
    ("moderada", 0.05, MIN_CASOS),
)
TASA_ATAQUE_ALTA = 0.05  # 5 % de las personas alojadas
VECINOS_PARA_AGRUPACION = 2  # vecinos con senal para considerar agrupacion espacial


def cola_poisson(k: int, mu: float) -> float:
    """P(X >= k) para X ~ Poisson(mu). Suma la cola directamente (sin restar de 1) para no perder precision."""
    if k <= 0:
        return 1.0
    if mu <= 0:
        return 0.0
    termino = math.exp(-mu + k * math.log(mu) - math.lgamma(k + 1))
    total, i = 0.0, k
    while i < k + 500:
        total += termino
        i += 1
        termino *= mu / i
        if termino < 1e-18 * total:
            break
    return min(1.0, total)


def _senal(serie: list[int], dias: int) -> Optional[dict]:
    """Estadistica de una serie diaria (mas antiguo -> mas reciente). Devuelve None si no hay casos recientes."""
    base, ventana = serie[: len(serie) - dias], serie[len(serie) - dias:]
    casos = sum(ventana)
    if casos == 0:
        return None
    tasa = max((sum(base) + PRIOR_CASOS) / (len(base) + PRIOR_DIAS), TASA_MINIMA_DIA)
    esperados = tasa * dias
    return {
        "casos": casos,
        "esperados": esperados,
        "p": cola_poisson(casos, esperados),
        "dias_base": len(base),
    }


def _nivel_por_estadistica(casos: int, p: float) -> Optional[str]:
    for nivel, p_max, casos_min in UMBRALES:
        if p < p_max and casos >= casos_min:
            return nivel
    return None


def _subir(nivel: str) -> str:
    return NIVELES[min(NIVELES.index(nivel) + 1, len(NIVELES) - 1)]


def detectar(albergues: Iterable[dict], dias: int = 3) -> dict:
    """
    albergues: [{"id", "poblacion", "vecinos": [{"id", "distancia_m"}], "series": {sindrome: [int, ...]}}]
    Todas las series de una consulta deben tener la misma longitud y mas dias que la ventana.
    """
    albergues = list(albergues)
    senales: dict[tuple[int, str], dict] = {}
    for a in albergues:
        for sindrome in SINDROMES_VIGILADOS:
            serie = a["series"].get(sindrome)
            if not serie or len(serie) <= dias:
                continue
            s = _senal(serie, dias)
            if s is not None:
                senales[(a["id"], sindrome)] = s

    brotes = []
    for a in albergues:
        for sindrome in SINDROMES_VIGILADOS:
            s = senales.get((a["id"], sindrome))
            if s is None:
                continue
            nivel = _nivel_por_estadistica(s["casos"], s["p"])
            if nivel is None:
                continue

            motivos = [
                f"{s['casos']} casos {ETIQUETA[sindrome]}s en {dias} día(s); "
                f"se esperaban {s['esperados']:.1f} según los {s['dias_base']} días previos"
            ]
            avisos = []
            if s["dias_base"] < 7:
                avisos.append("Línea base corta (menos de 7 días): la estimación es poco estable")

            poblacion = a.get("poblacion") or 0
            tasa_ataque = round(s["casos"] / poblacion, 3) if poblacion > 0 else None
            if tasa_ataque is not None and tasa_ataque >= TASA_ATAQUE_ALTA:
                nivel = _subir(nivel)
                motivos.append(f"Tasa de ataque de {tasa_ataque * 100:.1f} % de las personas alojadas")

            # Vecinos (PostGIS) con senal del mismo sindrome: agrupacion espacial.
            afectados = [
                v for v in a.get("vecinos", [])
                if (v["id"], sindrome) in senales
                and senales[(v["id"], sindrome)]["p"] < 0.05
                and senales[(v["id"], sindrome)]["casos"] >= MIN_CASOS
            ]
            if afectados:
                motivos.append(
                    f"{len(afectados)} albergue(s) cercano(s) también muestran exceso de casos de este síndrome"
                )
                if len(afectados) >= VECINOS_PARA_AGRUPACION:
                    nivel = _subir(nivel)
                    motivos.append("Agrupación espacial: tres o más albergues vecinos afectados")

            brotes.append({
                "albergue_id": a["id"],
                "sindrome": sindrome,
                "nivel": nivel,
                "casos_ventana": s["casos"],
                "esperados": round(s["esperados"], 2),
                "p_valor": float(f"{s['p']:.3g}"),
                "riesgo": round(min(1.0 - s["p"], 0.999), 3),
                "tasa_ataque": tasa_ataque,
                "vecinos_afectados": [v["id"] for v in afectados],
                "motivos": motivos,
                "avisos": avisos,
            })

    brotes.sort(key=lambda b: (-NIVELES.index(b["nivel"]), b["p_valor"], b["albergue_id"]))
    return {"brotes": brotes, "analizados": len(albergues), "version": VERSION}
