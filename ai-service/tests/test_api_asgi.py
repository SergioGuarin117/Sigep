"""Pruebas de la API real (FastAPI) llamada por ASGI, sin red ni httpx.
Se omiten si FastAPI no esta instalado; en el contenedor y en CI si lo esta."""
import asyncio
import json

import pytest

pytest.importorskip("fastapi")

from app import modelo  # noqa: E402
from app.main import app  # noqa: E402


@pytest.fixture(scope="module", autouse=True)
def _modelo_cargado():
    modelo.cargar()  # lo mismo que hace el arranque del servicio


def llamar(metodo, ruta, cuerpo=None, crudo=None):
    datos = crudo if crudo is not None else (json.dumps(cuerpo).encode() if cuerpo is not None else b"")
    salida = {"estado": None, "cuerpo": b""}

    async def receive():
        return {"type": "http.request", "body": datos, "more_body": False}

    async def send(mensaje):
        if mensaje["type"] == "http.response.start":
            salida["estado"] = mensaje["status"]
        elif mensaje["type"] == "http.response.body":
            salida["cuerpo"] += mensaje.get("body", b"")

    scope = {
        "type": "http", "asgi": {"version": "3.0"}, "http_version": "1.1", "method": metodo, "path": ruta,
        "raw_path": ruta.encode(), "query_string": b"", "root_path": "", "scheme": "http",
        "headers": [(b"content-type", b"application/json"), (b"content-length", str(len(datos)).encode())],
        "client": ("127.0.0.1", 1), "server": ("testserver", 80),
    }
    asyncio.run(app(scope, receive, send))
    try:
        return salida["estado"], json.loads(salida["cuerpo"] or b"null")
    except ValueError:
        return salida["estado"], None


BASE = {"edad": 40, "saturacion_oxigeno": 97, "conciencia": "alerta", "frecuencia_cardiaca": 80}


def test_salud():
    estado, cuerpo = llamar("GET", "/health")
    assert estado == 200 and cuerpo["estado"] == "ok"


def test_triage_responde_y_es_determinista():
    a = llamar("POST", "/triage/predecir", BASE)
    assert a[0] == 200 and a[1]["nivel"] in ("verde", "amarillo", "rojo", "negro")
    assert a == llamar("POST", "/triage/predecir", BASE)


def test_la_api_rechaza_datos_personales_con_422():
    assert llamar("POST", "/triage/predecir", {**BASE, "nombres": "Ana"})[0] == 422


def test_json_roto_y_tipos_equivocados_dan_422():
    assert llamar("POST", "/triage/predecir", crudo=b"{ no es json")[0] == 422
    assert llamar("POST", "/triage/predecir", cuerpo=[1, 2, 3])[0] == 422


def test_rutas_y_metodos_inexistentes():
    assert llamar("GET", "/triage/predecir")[0] == 405
    assert llamar("GET", "/no-existe")[0] == 404


def test_error_de_validacion_no_filtra_rutas_internas():
    _, cuerpo = llamar("POST", "/triage/predecir", {**BASE, "edad": "x"})
    assert "Traceback" not in json.dumps(cuerpo)
