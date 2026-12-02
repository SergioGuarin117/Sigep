"""Recomendador de recursos: reparte los excedentes de unos centros hacia los faltantes de otros.

Recibe solo cifras agregadas por centro (IPS o albergue) y recurso; nunca personas.
Es un reparto voraz y explicable (no un modelo opaco):
  1. Las necesidades se atienden de mayor a menor prioridad y, a igual prioridad, de mayor a menor faltante.
  2. Cada necesidad se cubre con los excedentes del MISMO recurso, empezando por el centro mas cercano.
  3. Lo que ningun excedente alcanza a cubrir se informa como "sin cubrir" para que el coordinador decida.
"""
from typing import Iterable, Optional

VERSION = "recursos-1.0"

DISTANCIA_DESCONOCIDA = 10**12  # un par sin distancia conocida se usa solo si no queda otra opcion


def _clave_centro(centro: dict) -> tuple[str, int]:
    return centro["tipo"], centro["id"]


def _km(metros: Optional[int]) -> str:
    return "distancia desconocida" if metros is None else f"a {metros / 1000:.1f} km"


def recomendar(necesidades: Iterable[dict], excedentes: Iterable[dict], distancias: Iterable[dict]) -> dict:
    """
    necesidades: [{tipo, clave, etiqueta, centro:{tipo,id,nombre}, faltante, prioridad}]
    excedentes:  [{tipo, clave, etiqueta, centro:{tipo,id,nombre}, disponible}]
    distancias:  [{origen:{tipo,id}, destino:{tipo,id}, metros}]  (se usa en ambos sentidos)
    """
    metros = {}
    for d in distancias:
        a, b = _clave_centro(d["origen"]), _clave_centro(d["destino"])
        metros[(a, b)] = d["metros"]
        metros.setdefault((b, a), d["metros"])

    restante = [dict(e, disponible=e["disponible"]) for e in excedentes]
    pedidos = sorted(
        necesidades,
        key=lambda n: (-n["prioridad"], -n["faltante"], n["tipo"], n["clave"], _clave_centro(n["centro"])),
    )

    recomendaciones, sin_cubrir = [], []
    for n in pedidos:
        falta = n["faltante"]
        destino = _clave_centro(n["centro"])
        candidatos = [
            e for e in restante
            if e["tipo"] == n["tipo"] and e["clave"] == n["clave"] and e["disponible"] > 0
            and _clave_centro(e["centro"]) != destino
        ]
        candidatos.sort(key=lambda e: (metros.get((_clave_centro(e["centro"]), destino), DISTANCIA_DESCONOCIDA),
                                       -e["disponible"], _clave_centro(e["centro"])))
        for e in candidatos:
            if falta <= 0:
                break
            cantidad = min(falta, e["disponible"])
            distancia = metros.get((_clave_centro(e["centro"]), destino))
            e["disponible"] -= cantidad
            falta -= cantidad
            recomendaciones.append({
                "tipo": n["tipo"],
                "clave": n["clave"],
                "etiqueta": n["etiqueta"],
                "cantidad": cantidad,
                "origen": e["centro"],
                "destino": n["centro"],
                "distancia_m": distancia,
                "prioridad": n["prioridad"],
                "justificacion": (
                    f"{n['centro'].get('nombre') or 'El destino'} tiene un faltante de {n['faltante']} "
                    f"({n['etiqueta']}); {e['centro'].get('nombre') or 'el origen'} tiene excedente "
                    f"({_km(distancia)})."
                ),
            })
        if falta > 0:
            sin_cubrir.append({
                "tipo": n["tipo"], "clave": n["clave"], "etiqueta": n["etiqueta"],
                "centro": n["centro"], "faltante": falta, "prioridad": n["prioridad"],
            })

    return {"recomendaciones": recomendaciones, "sin_cubrir": sin_cubrir, "version": VERSION}
