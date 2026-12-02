"""Contrato de la API: lo que recibe y devuelve POST /triage/predecir.

Los campos son los mismos que usa la API de Node. No se aceptan campos extra a proposito:
el servicio de IA nunca debe recibir nombres, documentos ni identificadores de personas.
"""
from typing import Literal, Optional

from pydantic import BaseModel, ConfigDict, Field, model_validator, field_validator

Nivel = Literal["verde", "amarillo", "rojo", "negro"]


class EntradaTriage(BaseModel):
    model_config = ConfigDict(extra="forbid")

    edad: Optional[float] = Field(None, ge=0, le=120)
    gestante: Optional[bool] = None
    frecuencia_cardiaca: Optional[int] = Field(None, ge=0, le=300)
    frecuencia_respiratoria: Optional[int] = Field(None, ge=0, le=100)
    presion_sistolica: Optional[int] = Field(None, ge=0, le=300)
    presion_diastolica: Optional[int] = Field(None, ge=0, le=200)
    temperatura: Optional[float] = Field(None, ge=25, le=45)
    saturacion_oxigeno: Optional[int] = Field(None, ge=0, le=100)
    conciencia: Optional[Literal["alerta", "voz", "dolor", "inconsciente"]] = None
    sintomas: list[str] = Field(default_factory=list, max_length=20)
    estado_clinico: Optional[Literal["estable", "observacion", "grave", "critico"]] = None
    requiere_traslado: Optional[bool] = None

    @model_validator(mode="after")
    def _validar(self):
        if any(len(s) > 60 for s in self.sintomas):
            raise ValueError("cada síntoma admite máximo 60 caracteres")
        if (self.presion_sistolica is not None and self.presion_diastolica is not None
                and self.presion_diastolica > self.presion_sistolica):
            raise ValueError("la presión diastólica no puede superar la sistólica")
        return self


class Factor(BaseModel):
    variable: str
    descripcion: str
    impacto: float


class SalidaTriage(BaseModel):
    nivel: Nivel
    probabilidades: dict[str, float]
    puntaje: int
    confianza: Literal["alta", "media", "baja"]
    factores: list[Factor]
    avisos: list[str]
    version_modelo: str


# ---------------------------------------------------------------- brotes
SindromeVigilado = Literal["febril", "gastrointestinal", "respiratorio", "trauma", "otro"]
NivelAlerta = Literal["moderada", "alta", "critica"]


class Vecino(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: int = Field(ge=1)
    distancia_m: int = Field(ge=0)


class AlbergueSerie(BaseModel):
    """Conteos diarios de casos NUEVOS por sindrome (mas antiguo -> mas reciente). Solo cifras agregadas."""
    model_config = ConfigDict(extra="forbid")
    id: int = Field(ge=1)
    poblacion: int = Field(0, ge=0, le=1_000_000)
    vecinos: list[Vecino] = Field(default_factory=list, max_length=50)
    series: dict[SindromeVigilado, list[int]]

    @field_validator("series")
    @classmethod
    def _series(cls, v):
        for serie in v.values():
            if len(serie) > 90 or any(n < 0 or n > 100_000 for n in serie):
                raise ValueError("serie invalida: maximo 90 dias y conteos entre 0 y 100000")
        return v


class EntradaBrotes(BaseModel):
    model_config = ConfigDict(extra="forbid")
    dias: int = Field(3, ge=1, le=14)
    albergues: list[AlbergueSerie] = Field(max_length=300)

    @model_validator(mode="after")
    def _misma_longitud(self):
        largos = {len(s) for a in self.albergues for s in a.series.values()}
        if len(largos) > 1:
            raise ValueError("todas las series deben tener la misma longitud")
        if largos and min(largos) <= self.dias:
            raise ValueError("cada serie debe tener mas dias que la ventana de analisis")
        return self


class Brote(BaseModel):
    albergue_id: int
    sindrome: Literal["febril", "gastrointestinal", "respiratorio"]
    nivel: NivelAlerta
    casos_ventana: int
    esperados: float
    p_valor: float
    riesgo: float
    tasa_ataque: Optional[float] = None
    vecinos_afectados: list[int]
    motivos: list[str]
    avisos: list[str]


class SalidaBrotes(BaseModel):
    brotes: list[Brote]
    analizados: int
    version: str


# ---------------------------------------------------------------- recursos
TipoRecurso = Literal["cama", "medicamento", "insumo", "personal"]


class Centro(BaseModel):
    """IPS o albergue. Solo un identificador y el nombre del lugar (nunca datos de personas)."""
    model_config = ConfigDict(extra="forbid")
    tipo: Literal["ips", "albergue"]
    id: int = Field(ge=1)
    nombre: Optional[str] = Field(None, max_length=160)


class CentroRef(BaseModel):
    model_config = ConfigDict(extra="forbid")
    tipo: Literal["ips", "albergue"]
    id: int = Field(ge=1)


class Necesidad(BaseModel):
    model_config = ConfigDict(extra="forbid")
    tipo: TipoRecurso
    clave: str = Field(min_length=1, max_length=80)
    etiqueta: str = Field(min_length=1, max_length=120)
    centro: Centro
    faltante: int = Field(ge=1, le=100_000)
    prioridad: int = Field(2, ge=1, le=3)


class Excedente(BaseModel):
    model_config = ConfigDict(extra="forbid")
    tipo: TipoRecurso
    clave: str = Field(min_length=1, max_length=80)
    etiqueta: str = Field(min_length=1, max_length=120)
    centro: Centro
    disponible: int = Field(ge=1, le=100_000)


class Distancia(BaseModel):
    model_config = ConfigDict(extra="forbid")
    origen: CentroRef
    destino: CentroRef
    metros: int = Field(ge=0, le=10_000_000)


class EntradaRecursos(BaseModel):
    model_config = ConfigDict(extra="forbid")
    necesidades: list[Necesidad] = Field(max_length=500)
    excedentes: list[Excedente] = Field(max_length=500)
    distancias: list[Distancia] = Field(default_factory=list, max_length=20_000)


class Recomendacion(BaseModel):
    tipo: TipoRecurso
    clave: str
    etiqueta: str
    cantidad: int
    origen: Centro
    destino: Centro
    distancia_m: Optional[int] = None
    prioridad: int
    justificacion: str


class SinCubrir(BaseModel):
    tipo: TipoRecurso
    clave: str
    etiqueta: str
    centro: Centro
    faltante: int
    prioridad: int


class SalidaRecursos(BaseModel):
    recomendaciones: list[Recomendacion]
    sin_cubrir: list[SinCubrir]
    version: str
