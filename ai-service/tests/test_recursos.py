import pytest
from pydantic import ValidationError

from app import recursos
from app.esquemas import EntradaRecursos


def ips(i, nombre=None):
    return {"tipo": "ips", "id": i, "nombre": nombre or f"IPS {i}"}


def alb(i):
    return {"tipo": "albergue", "id": i, "nombre": f"Albergue {i}"}


def ref(c):
    return {"tipo": c["tipo"], "id": c["id"]}


def dist(a, b, m):
    return {"origen": ref(a), "destino": ref(b), "metros": m}


def necesidad(centro, faltante, clave="uci", tipo="cama", prioridad=2):
    return {"tipo": tipo, "clave": clave, "etiqueta": f"Camas {clave}", "centro": centro, "faltante": faltante, "prioridad": prioridad}


def exceso(centro, disponible, clave="uci", tipo="cama"):
    return {"tipo": tipo, "clave": clave, "etiqueta": f"Camas {clave}", "centro": centro, "disponible": disponible}


def test_sin_necesidades_no_recomienda():
    r = recursos.recomendar([], [exceso(ips(1), 5)], [])
    assert r["recomendaciones"] == [] and r["sin_cubrir"] == [] and r["version"] == recursos.VERSION


def test_usa_primero_el_centro_mas_cercano():
    r = recursos.recomendar(
        [necesidad(ips(1), 2)],
        [exceso(ips(2), 5), exceso(ips(3), 5)],
        [dist(ips(2), ips(1), 9000), dist(ips(3), ips(1), 3000)],
    )
    assert [(x["origen"]["id"], x["cantidad"]) for x in r["recomendaciones"]] == [(3, 2)]
    assert r["recomendaciones"][0]["distancia_m"] == 3000
    assert "IPS 1" in r["recomendaciones"][0]["justificacion"] and "3.0 km" in r["recomendaciones"][0]["justificacion"]


def test_reparte_entre_varios_origenes_y_reporta_lo_que_no_cubre():
    r = recursos.recomendar(
        [necesidad(ips(1), 7)],
        [exceso(ips(2), 3), exceso(ips(3), 2)],
        [dist(ips(2), ips(1), 1000), dist(ips(3), ips(1), 2000)],
    )
    assert [(x["origen"]["id"], x["cantidad"]) for x in r["recomendaciones"]] == [(2, 3), (3, 2)]
    assert r["sin_cubrir"][0]["faltante"] == 2 and r["sin_cubrir"][0]["centro"]["id"] == 1


def test_mayor_prioridad_se_atiende_primero_con_un_excedente_limitado():
    r = recursos.recomendar(
        [necesidad(ips(1), 4, prioridad=1), necesidad(ips(2), 4, prioridad=3)],
        [exceso(ips(3), 4)],
        [dist(ips(3), ips(1), 100), dist(ips(3), ips(2), 9000)],
    )
    assert [x["destino"]["id"] for x in r["recomendaciones"]] == [2]
    assert r["sin_cubrir"][0]["centro"]["id"] == 1


def test_un_excedente_no_se_usa_dos_veces():
    r = recursos.recomendar(
        [necesidad(ips(1), 3), necesidad(ips(2), 3)],
        [exceso(ips(3), 4)],
        [dist(ips(3), ips(1), 1000), dist(ips(3), ips(2), 1000)],
    )
    assert sum(x["cantidad"] for x in r["recomendaciones"]) == 4
    assert sum(x["faltante"] for x in r["sin_cubrir"]) == 2


def test_solo_cruza_el_mismo_recurso():
    r = recursos.recomendar(
        [necesidad(ips(1), 2, clave="uci")],
        [exceso(ips(2), 5, clave="general"), exceso(ips(3), 5, tipo="medicamento", clave="uci")],
        [],
    )
    assert r["recomendaciones"] == [] and r["sin_cubrir"][0]["faltante"] == 2


def test_nunca_se_recomienda_a_si_mismo():
    r = recursos.recomendar([necesidad(ips(1), 2)], [exceso(ips(1), 9)], [])
    assert r["recomendaciones"] == [] and len(r["sin_cubrir"]) == 1


def test_ips_y_albergue_con_el_mismo_id_son_centros_distintos():
    r = recursos.recomendar(
        [necesidad(alb(1), 1, tipo="personal", clave="enfermeria")],
        [exceso(ips(1), 2, tipo="personal", clave="enfermeria")],
        [dist(ips(1), alb(1), 4200)],
    )
    assert r["recomendaciones"][0]["origen"]["tipo"] == "ips" and r["recomendaciones"][0]["destino"]["tipo"] == "albergue"


def test_distancia_desconocida_se_usa_al_final_y_sale_nula():
    r = recursos.recomendar(
        [necesidad(ips(1), 3)],
        [exceso(ips(2), 3), exceso(ips(3), 3)],
        [dist(ips(3), ips(1), 5000)],
    )
    assert r["recomendaciones"][0]["origen"]["id"] == 3
    r2 = recursos.recomendar([necesidad(ips(1), 3)], [exceso(ips(2), 3)], [])
    assert r2["recomendaciones"][0]["distancia_m"] is None
    assert "desconocida" in r2["recomendaciones"][0]["justificacion"]


def test_esquema_rechaza_campos_de_personas_y_valores_invalidos():
    base = {"necesidades": [], "excedentes": [], "distancias": []}
    EntradaRecursos(**base)
    with pytest.raises(ValidationError):
        EntradaRecursos(**base, paciente="Ana")
    with pytest.raises(ValidationError):
        EntradaRecursos(necesidades=[{**necesidad(ips(1), 0)}], excedentes=[])
    with pytest.raises(ValidationError):
        EntradaRecursos(necesidades=[{**necesidad(ips(1), 1), "documento": "123"}], excedentes=[])
