import math

import pytest

from app import brotes
from app.esquemas import EntradaBrotes


def serie(base, ventana):
    return base + ventana


def albergue(id, gastro, vecinos=(), poblacion=100, **otras):
    series = {"gastrointestinal": gastro}
    series.update(otras)
    return {"id": id, "poblacion": poblacion, "vecinos": [{"id": v, "distancia_m": 1500} for v in vecinos], "series": series}


BASE_CALMA = [0, 1, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 0, 0, 1, 0, 0]  # 18 dias, ~0.28/dia


def test_cola_poisson_valores_conocidos():
    assert brotes.cola_poisson(0, 2.0) == 1.0
    # P(X>=1 | mu=1) = 1 - e^-1
    assert math.isclose(brotes.cola_poisson(1, 1.0), 1 - math.exp(-1), rel_tol=1e-9)
    # P(X>=3 | mu=0.3) = 1 - e^-0.3 (1 + .3 + .045)
    esperado = 1 - math.exp(-0.3) * (1 + 0.3 + 0.045)
    assert math.isclose(brotes.cola_poisson(3, 0.3), esperado, rel_tol=1e-9)
    assert brotes.cola_poisson(5, 0.0) == 0.0


def test_sin_casos_recientes_no_alerta():
    r = brotes.detectar([albergue(1, serie(BASE_CALMA, [0, 0, 0]))])
    assert r["brotes"] == [] and r["analizados"] == 1


def test_ruido_normal_no_alerta():
    # 1 caso en la ventana con linea base de ~0.28/dia
    assert brotes.detectar([albergue(1, serie(BASE_CALMA, [0, 1, 0]))])["brotes"] == []
    # 2 casos tampoco llegan al minimo
    assert brotes.detectar([albergue(1, serie(BASE_CALMA, [1, 0, 1]))])["brotes"] == []


def test_exceso_moderado():
    r = brotes.detectar([albergue(1, serie(BASE_CALMA, [1, 1, 1]), poblacion=300)])
    assert len(r["brotes"]) == 1
    b = r["brotes"][0]
    assert b["nivel"] == "moderada" and b["casos_ventana"] == 3 and b["sindrome"] == "gastrointestinal"
    assert 0.9 < b["riesgo"] <= 0.999
    assert "3 casos" in b["motivos"][0]


def test_exceso_alto_y_critico_por_conteo():
    alta = brotes.detectar([albergue(1, serie(BASE_CALMA, [2, 2, 2]), poblacion=500)])["brotes"][0]
    assert alta["nivel"] == "alta"
    critica = brotes.detectar([albergue(1, serie(BASE_CALMA, [3, 3, 3]), poblacion=500)])["brotes"][0]
    assert critica["nivel"] == "critica"


def test_tasa_de_ataque_sube_un_nivel():
    sin = brotes.detectar([albergue(1, serie(BASE_CALMA, [1, 1, 1]), poblacion=300)])["brotes"][0]
    con = brotes.detectar([albergue(1, serie(BASE_CALMA, [1, 1, 1]), poblacion=40)])["brotes"][0]
    assert sin["nivel"] == "moderada" and con["nivel"] == "alta"
    assert con["tasa_ataque"] == 0.075
    assert any("Tasa de ataque" in m for m in con["motivos"])


def test_agrupacion_espacial():
    ventana = [1, 1, 1]
    aislado = brotes.detectar([albergue(1, serie(BASE_CALMA, ventana), poblacion=300)])["brotes"][0]
    cluster = brotes.detectar([
        albergue(1, serie(BASE_CALMA, ventana), vecinos=[2, 3], poblacion=300),
        albergue(2, serie(BASE_CALMA, ventana), vecinos=[1, 3], poblacion=300),
        albergue(3, serie(BASE_CALMA, ventana), vecinos=[1, 2], poblacion=300),
    ])
    assert aislado["nivel"] == "moderada"
    assert all(b["nivel"] == "alta" for b in cluster["brotes"]) and len(cluster["brotes"]) == 3
    assert sorted(cluster["brotes"][0]["vecinos_afectados"]) in ([2, 3], [1, 3], [1, 2])
    assert any("Agrupación espacial" in m for m in cluster["brotes"][0]["motivos"])


def test_un_vecino_solo_agrega_motivo():
    r = brotes.detectar([
        albergue(1, serie(BASE_CALMA, [1, 1, 1]), vecinos=[2], poblacion=300),
        albergue(2, serie(BASE_CALMA, [1, 1, 1]), vecinos=[1], poblacion=300),
    ])
    assert all(b["nivel"] == "moderada" for b in r["brotes"])
    assert r["brotes"][0]["vecinos_afectados"]


def test_vecino_sin_senal_no_cuenta():
    r = brotes.detectar([
        albergue(1, serie(BASE_CALMA, [1, 1, 1]), vecinos=[2, 3], poblacion=300),
        albergue(2, serie(BASE_CALMA, [0, 0, 0])),
        albergue(3, serie(BASE_CALMA, [0, 1, 0])),
    ])
    assert len(r["brotes"]) == 1 and r["brotes"][0]["vecinos_afectados"] == []
    assert r["brotes"][0]["nivel"] == "moderada"


def test_sindromes_no_infecciosos_se_ignoran():
    s = serie(BASE_CALMA, [5, 5, 5])
    r = brotes.detectar([{"id": 1, "poblacion": 100, "vecinos": [], "series": {"trauma": s, "otro": s}}])
    assert r["brotes"] == []


def test_linea_base_corta_avisa():
    r = brotes.detectar([albergue(1, [0, 0, 0, 3, 3, 3])], dias=3)
    assert r["brotes"] and any("Línea base corta" in a for a in r["brotes"][0]["avisos"])


def test_linea_base_alta_no_alerta_por_el_mismo_numero():
    # Un albergue con muchos casos habituales (3/dia) no alerta con 3 casos al dia.
    habitual = [3] * 18
    assert brotes.detectar([albergue(1, serie(habitual, [3, 3, 3]), poblacion=300)])["brotes"] == []


def test_orden_por_gravedad():
    r = brotes.detectar([
        albergue(1, serie(BASE_CALMA, [1, 1, 1]), poblacion=300),
        albergue(2, serie(BASE_CALMA, [3, 3, 3]), poblacion=500),
    ])
    assert [b["albergue_id"] for b in r["brotes"]] == [2, 1]


def test_esquema_valida_longitudes_y_privacidad():
    ok = {"dias": 3, "albergues": [{"id": 1, "poblacion": 10, "series": {"febril": [0] * 10}}]}
    EntradaBrotes(**ok)
    with pytest.raises(Exception):
        EntradaBrotes(dias=3, albergues=[{"id": 1, "series": {"febril": [0, 0, 0]}}])  # sin base
    with pytest.raises(Exception):
        EntradaBrotes(dias=3, albergues=[{"id": 1, "series": {"febril": [0] * 8, "otro": [0] * 9}}])
    with pytest.raises(Exception):
        EntradaBrotes(dias=3, albergues=[{"id": 1, "nombre": "Juan", "series": {"febril": [0] * 8}}])
    with pytest.raises(Exception):
        EntradaBrotes(dias=3, albergues=[{"id": 1, "series": {"febril": [0] * 8, "ebola": [0] * 8}}])
