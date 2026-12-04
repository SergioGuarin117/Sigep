# Manual · Médico de triage

**Tu trabajo:** la decisión clínica. El sistema sugiere; **tú confirmas el nivel final**. Pestañas: **Inicio · Alertas · Casos · Red**.
Lee antes [lo que es igual para todos](README.md).

## Qué puedes y qué no

| Puedes | No puedes |
|---|---|
| **Confirmar el nivel final de triage** (solo tú) | Editar camas, inventario o personal de una IPS |
| Todo lo del brigadista: registrar y evaluar pacientes | Generar ni aprobar recomendaciones de recursos |
| Dar de alta (cerrar) o reabrir casos | Gestionar usuarios |
| Crear y cambiar el estado de alertas **en cualquier albergue** | Reabrir una alerta ya resuelta (solo el coordinador) |
| Ver la matriz demanda vs. capacidad y las recomendaciones (solo lectura) | Ver reportes |

## Confirmar el triage

1. En **Casos**, usa el filtro **Por confirmar**: aparecen los casos con evaluación sin decidir, los más graves primero (rojo, negro, amarillo, verde).
2. Abre el paciente. Verás:
   - **El nivel sugerido por las reglas** y sus **motivos** (qué regla se activó y por qué),
   - la **segunda opinión de la IA**: nivel, probabilidad de cada nivel, **factores** que más pesaron, **confianza** y si **coincide con las reglas**,
   - los **avisos** (datos faltantes, «un verde con pocos signos no descarta gravedad»).
3. **Si la IA y las reglas no coinciden**, míralo con más atención: es justo el caso donde tu criterio más importa.
4. En **Confirmar nivel de triage** elige Verde, Amarillo, Rojo o Negro y toca **Confirmar nivel**. Puedes elegir un nivel distinto al sugerido; la app recuerda lo que el sistema había sugerido.
5. **Se confirma una sola vez por evaluación.** Si el paciente cambia, registra una **evaluación nueva** y confírmala. Queda quién confirmó y cuándo.

Ningún nivel se vuelve «final» sin ti. Si el servicio de IA falla, la evaluación se guarda igual con las reglas; tú sigues pudiendo confirmar.
Las reglas son criterios simplificados de apoyo y la IA se entrenó con **datos sintéticos**: **no están validadas clínicamente**. Tu juicio manda.

## Casos y altas
- Para dar de alta a una persona, abre su ficha y toca **Dar de alta**; queda como *Dado de alta* y deja de contar en la demanda de camas. Si fue un error, toca **Reabrir caso**. El alta se pide al servidor: un paciente «Sin enviar» primero debe enviarse.
- Un caso cerrado no admite evaluaciones nuevas.

## Alertas
- **Nueva alerta** (síndrome, nivel, título) para reportar un cuadro que observas (por ejemplo, diarrea en varios pacientes del mismo albergue).
- **Cambiar estado**: *Evaluación → Seguimiento → Intervención → Resuelta*, con una nota opcional; queda el historial de quién y cuándo.
- Las alertas de origen **IA** las genera el sistema al detectar un exceso de casos frente a lo esperado (explica «Por qué se generó»). Una alerta de IA no es un diagnóstico: verifica.

## Matriz de recursos (desde Inicio)
Muestra, por hospital y albergue, la demanda de camas frente a las disponibles. Tú la consultas para decidir traslados; las decisiones de reparto las toma el coordinador.

## Sin señal
Puedes registrar y evaluar; **confirmar un nivel necesita conexión** (es una decisión que debe quedar firmada en el servidor).
