# Servicio de IA (`ai-service`)

Servicio independiente en Python (FastAPI) que corre en su propio contenedor (`sigep-ai`, puerto 8000).
Ofrece **triage asistido**, **detección de brotes** y el **recomendador de recursos**; el OCR llega en una rama posterior.

## Flujo

```
App Android --> API Node --(reglas-v1)--> sugerencia principal
                    |
                    +--> ai-service  POST /triage/predecir --> segunda opinión (modelo)
                    |
                    +--> evaluaciones_triage.explicacion_ia (JSON): motivos de las reglas + ia
```

El médico ve ambas y **confirma** el nivel final. Si el servicio de IA no responde (3 s de límite), la evaluación se guarda
igual con `sugerencia_ia.disponible = false`.

## Endpoints del servicio

| Ruta | Qué hace |
|---|---|
| `GET /health` | Estado, versión del modelo y métricas de validación |
| `POST /triage/predecir` | Recibe signos vitales, síntomas, edad, gestación, conciencia, estado clínico y traslado; devuelve `nivel`, `probabilidades`, `puntaje`, `confianza`, `factores`, `avisos` y `version_modelo`. Rechaza (422) valores fuera de rango y **cualquier campo extra** (por ejemplo `nombres`) |
| `POST /brotes/detectar` | Recibe conteos diarios de casos nuevos por albergue y síndrome (más población y albergues vecinos); devuelve los brotes con `nivel`, `casos_ventana`, `esperados`, `p_valor`, `riesgo`, `tasa_ataque`, `vecinos_afectados`, `motivos` y `avisos`. Solo cifras: rechaza (422) cualquier campo extra |
| `POST /recursos/recomendar` | Recibe necesidades (faltantes) y excedentes por centro (IPS o albergue) y recurso, más las distancias entre centros; devuelve `recomendaciones` (origen, destino, cantidad, `distancia_m`, `prioridad`, `justificacion`) y `sin_cubrir`. Solo cifras: rechaza (422) cualquier campo extra |
| `GET /docs` | Documentación interactiva (Swagger) |

## El modelo

- **Algoritmo:** bosque aleatorio (scikit-learn, 200 árboles, clases balanceadas).
- **Entradas (28):** edad, 6 signos vitales, una marca de «no medido» por cada signo, conciencia, gestación, traslado,
  estado clínico, cuántos signos se midieron y 10 síntomas.
- **Salida:** nivel verde, amarillo, rojo o negro con la probabilidad de cada uno. El `puntaje` (0-100) es el riesgo
  esperado: 0 · verde, 30 · amarillo, 75 · rojo y 100 · negro, ponderados por su probabilidad.
- **Confianza:** `alta` con probabilidad ≥ 0,8; `media` ≥ 0,6; `baja` por debajo o con menos de 2 signos medidos.
- **Explicación:** por oclusión. Se normaliza cada variable y se mide cuánto baja la probabilidad del nivel predicho;
  las 4 que más la bajan se devuelven como `factores`.
- **Datos:** **sintéticos** (`app/datos.py`). Se simulan personas con gravedad latente y se etiquetan con una escala de
  puntos inspirada en NEWS2/START, con 5 % de ruido y signos faltantes. Exactitud de validación ≈ 93 % sobre esos
  mismos datos sintéticos.

### Límites (decirlo en la presentación)

- No hay datos clínicos reales en el proyecto: el modelo demuestra el flujo completo, **no está validado clínicamente**.
  Con datos reales de un albergue habría que reentrenarlo (`python -m app.entrenar`) y validarlo con profesionales.
- La exactitud alta se mide contra etiquetas que salen de reglas parecidas: indica que el modelo aprendió el criterio,
  no que acierte con pacientes reales.
- La IA solo sugiere; el sistema nunca asigna un nivel sin confirmación médica.

## Detección de brotes (`app/brotes.py`)

No es un modelo entrenado sino estadística simple y explicable:

- **Exceso de casos.** Por albergue y síndrome infeccioso (febril, gastrointestinal, respiratorio) compara los casos de
  los últimos 3 días con lo esperado según los ~18 días previos (tasa suavizada, con mínimo de 0,1 casos/día) usando la
  cola de una distribución de Poisson. Mínimo 3 casos.
- **Niveles.** `moderada`: p < 0,05; `alta`: p < 0,01 y 5 casos o más; `critica`: p < 0,001 y 8 o más.
- **Tasa de ataque.** Con 5 % o más de las personas alojadas afectadas, sube un nivel.
- **Agrupación espacial.** Los vecinos los calcula PostGIS en el backend. Con 2 o más albergues vecinos con señal del
  mismo síndrome, sube un nivel; con uno, solo lo anota en los motivos.
- **Límites.** Con poco historial la línea base es inestable (el servicio lo avisa); no distingue causas ni reemplaza la
  vigilancia epidemiológica: las alertas son para que una persona las revise y decida.

## Recomendador de recursos (`app/recursos.py`)

También es explicable (no un modelo entrenado): un reparto voraz de excedentes hacia faltantes.

1. Las necesidades se atienden de mayor a menor **prioridad** (3 = sin camas críticas, sin stock o sin personal; 1 = ajustado)
   y, a igual prioridad, de mayor a menor faltante.
2. Cada necesidad se cubre solo con excedentes del **mismo recurso**, empezando por el centro **más cercano** (distancias de PostGIS).
3. Un excedente no se usa dos veces; lo que no se alcanza a cubrir se devuelve en `sin_cubrir` para que el coordinador decida.

Qué es una necesidad o un excedente lo decide el backend (`services/matrizRecursos.js`, ver `docs/api.md`): la IA solo reparte.
No decide qué se aprueba: las recomendaciones quedan `sugeridas` hasta que el coordinador las aprueba o las rechaza.

## Privacidad

Al servicio solo viajan datos clínicos (triage) o conteos agregados por albergue y día (brotes) o faltantes y excedentes por centro (recursos). El backend no envía
nombres, documentos, notas libres ni identificadores de personas, y el esquema del servicio rechaza campos desconocidos.

## Pruebas

- `cd ai-service && pip install -r requirements-dev.txt && pytest` (modelo, esquemas y API).
- `cd backend && npm test` (reglas, cliente de IA y tarea periódica, con un servidor falso).
