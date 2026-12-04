"""Pruebas del contrato (esquemas) y del comportamiento del modelo ante entradas limite o hostiles.
No necesitan FastAPI ni red: validan los mismos esquemas que usa la API."""
import pytest
from pydantic import ValidationError

from app import modelo
from app.esquemas import EntradaBrotes, EntradaRecursos, EntradaTriage


@pytest.fixture(scope="module")
def clf():
    return modelo.entrenar(n=8000, guardar=False)[0]


BASE = {"edad": 40, "saturacion_oxigeno": 97, "conciencia": "alerta", "frecuencia_cardiaca": 80,
        "frecuencia_respiratoria": 16, "presion_sistolica": 120, "presion_diastolica": 80, "temperatura": 36.8}


def predecir(clf, datos):
    return modelo.predecir(EntradaTriage(**datos).model_dump(), clf)


def test_triage_respuesta_bien_formada(clf):
    r = predecir(clf, BASE)
    assert r["nivel"] in ("verde", "amarillo", "rojo", "negro")
    assert 0 <= r["puntaje"] <= 100
    assert abs(sum(r["probabilidades"].values()) - 1) < 0.01
    assert r["confianza"] in ("alta", "media", "baja")


def test_triage_es_determinista(clf):
    assert predecir(clf, BASE) == predecir(clf, BASE)


def test_triage_cuerpo_vacio_no_inventa_certeza(clf):
    r = predecir(clf, {})
    assert r["confianza"] == "baja" and len(r["avisos"]) >= 1


def test_saturacion_baja_no_reduce_la_gravedad(clf):
    assert predecir(clf, {**BASE, "saturacion_oxigeno": 82})["puntaje"] >= predecir(clf, BASE)["puntaje"]


def test_extremos_validos_no_rompen_el_modelo(clf):
    extremos = [
        {"edad": 0, "saturacion_oxigeno": 0, "frecuencia_cardiaca": 0, "frecuencia_respiratoria": 0, "presion_sistolica": 0, "presion_diastolica": 0, "temperatura": 25},
        {"edad": 120, "saturacion_oxigeno": 100, "frecuencia_cardiaca": 300, "frecuencia_respiratoria": 100, "presion_sistolica": 300, "presion_diastolica": 200, "temperatura": 45},
        {"sintomas": ["x"] * 20},
    ]
    for datos in extremos:
        r = predecir(clf, datos)
        assert 0 <= r["puntaje"] <= 100, datos


def test_texto_malicioso_en_sintomas_es_solo_texto(clf):
    r = predecir(clf, {**BASE, "sintomas": ["'; DROP TABLE pacientes; --", "<script>alert(1)</script>", "\u0000\u202e"]})
    assert r["nivel"] in ("verde", "amarillo", "rojo", "negro")


@pytest.mark.parametrize("campo", ["nombres", "apellidos", "numero_documento", "telefono", "nombre", "correo", "paciente_id"])
def test_el_contrato_de_triage_rechaza_datos_personales(campo):
    # Privacidad por diseño: sin campos extra, un descuido en Node no puede filtrar datos personales a la IA.
    with pytest.raises(ValidationError):
        EntradaTriage(**{**BASE, campo: "Ana Perez 123"})


@pytest.mark.parametrize("cambio", [
    {"edad": 121}, {"edad": -1}, {"saturacion_oxigeno": 101}, {"saturacion_oxigeno": -1}, {"temperatura": 24.9}, {"temperatura": 45.1},
    {"frecuencia_cardiaca": 301}, {"frecuencia_respiratoria": 101}, {"presion_sistolica": 80, "presion_diastolica": 90},
    {"conciencia": "dormido"}, {"estado_clinico": "mal"}, {"sintomas": ["x"] * 21}, {"sintomas": ["x" * 61]},
    {"edad": "cuarenta"}, {"gestante": "si"}, {"sintomas": "fiebre"}, {"edad": float("nan")},
])
def test_triage_valores_fuera_de_rango_o_de_tipo_se_rechazan(cambio):
    with pytest.raises(ValidationError):
        EntradaTriage(**{**BASE, **cambio})


def serie(n=10, **extra):
    return {"id": 1, "series": {"febril": [0] * n}, **extra}


@pytest.mark.parametrize("cuerpo", [
    {"dias": 15, "albergues": []},
    {"dias": 0, "albergues": []},
    {"dias": 3, "albergues": [{"id": 1, "series": {"febril": [1, 2, -3, 4, 5]}}]},
    {"dias": 3, "albergues": [{"id": 1, "series": {"febril": [0] * 91}}]},
    {"dias": 3, "albergues": [{"id": 1, "series": {"febril": [0, 0, 100_001, 0, 0]}}]},
    {"dias": 3, "albergues": [{"id": 1, "series": {"febril": [1, 2, 3]}}]},
    {"dias": 3, "albergues": [{"id": 1, "series": {"febril": [0] * 6, "respiratorio": [0] * 7}}]},
    {"dias": 3, "albergues": [{"id": 1, "series": {"ebola": [0] * 6}}]},
    {"dias": 3, "albergues": [serie(6, nombre="Albergue X")]},
    {"dias": 3, "albergues": [{"id": 0, "series": {"febril": [0] * 6}}]},
    {"dias": 3, "albergues": [{"id": i, "series": {"febril": [0] * 6}} for i in range(1, 302)]},
    {"dias": 3, "albergues": [{"id": 1, "poblacion": 1_000_001, "series": {"febril": [0] * 6}}]},
    {"dias": 3, "albergues": [{"id": 1, "vecinos": [{"id": 2, "distancia_m": -5}], "series": {"febril": [0] * 6}}]},
])
def test_brotes_entradas_invalidas(cuerpo):
    with pytest.raises(ValidationError):
        EntradaBrotes(**cuerpo)


def test_brotes_entrada_valida_pasa():
    e = EntradaBrotes(dias=3, albergues=[serie(10, poblacion=200)])
    assert e.albergues[0].id == 1


@pytest.mark.parametrize("cuerpo", [
    {"necesidades": "x", "excedentes": []},
    {"necesidades": [{"tipo": "oro", "clave": "a", "etiqueta": "b", "centro": {"tipo": "ips", "id": 1}, "faltante": 1}], "excedentes": []},
    {"necesidades": [{"tipo": "cama", "clave": "a", "etiqueta": "b", "centro": {"tipo": "ips", "id": 1}, "faltante": 0}], "excedentes": []},
    {"necesidades": [{"tipo": "cama", "clave": "a", "etiqueta": "b", "centro": {"tipo": "ips", "id": 1, "director": "Ana"}, "faltante": 1}], "excedentes": []},
    {"necesidades": [], "excedentes": [{"tipo": "cama", "clave": "a", "etiqueta": "b", "centro": {"tipo": "ips", "id": 1}, "disponible": 100_001}]},
    {"necesidades": [], "excedentes": [], "distancias": [{"origen": {"tipo": "ips", "id": 1}, "destino": {"tipo": "albergue", "id": 2}, "metros": -1}]},
])
def test_recursos_entradas_invalidas(cuerpo):
    with pytest.raises(ValidationError):
        EntradaRecursos(**cuerpo)
