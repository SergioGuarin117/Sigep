# Manual · Brigadista de campo

**Tu trabajo:** estar donde están los afectados, registrarlos y tomar sus signos vitales para que el sistema sugiera quién necesita atención primero.
Pestañas: **Inicio · Alertas · Casos · Red**. Antes de empezar lee [lo que es igual para todos](README.md).

## Qué puedes y qué no

| Puedes | No puedes |
|---|---|
| Registrar pacientes con sus condiciones previas y alergias | Confirmar el nivel final de triage (lo hace el médico) |
| Escanear el documento para llenar los datos | Dar de alta (cerrar) o reabrir un caso |
| Registrar una evaluación de triage (signos vitales y síntomas) | Borrar registros de la historia clínica |
| Corregir la condición clínica (signos vitales) de un paciente ya registrado | Ver reportes ni la matriz de recursos |
| Ver alertas; crear una alerta **solo de tu albergue** | Cambiar el estado de una alerta |
| Registrar factores de riesgo **solo de tu albergue** (agua, hacinamiento, desechos) | Editar camas, inventario o personal de un hospital |
| Ver la capacidad de la Red (solo lectura) | |

> Hoy la app **no** tiene pantalla para editar los datos personales de un paciente ya registrado, ni para grupos familiares ni para cargar listas de morbilidades, medicamentos y vacunas: eso existe en la API ([api.md](../api.md)) y llegará a la app en una versión futura. Revisa bien los datos **antes** de confirmar el registro.

Para trabajar en un albergue concreto, el coordinador debe **asignártelo**. Sin albergue asignado puedes registrar pacientes, pero no alertas ni factores de riesgo.

## Registrar a una persona que llega

1. En **Inicio** toca **Registrar afectado** (o en **Casos**, **Registrar paciente +**).
2. **Paso 1 · Datos del paciente.** Nombre y apellido son obligatorios. Escribe el documento o toca **Escanear documento** (cámara o galería):
   la app lee el texto y llena los campos; **revísalos siempre**, el escáner puede equivocarse (*Ver texto leído por el escáner*).
   Elige tipo de sangre (si no se conoce, «Desconocido»), el **centro de acogida**, si es **persona gestante** y las condiciones previas o alergias.
3. **Paso 2 · Observaciones.** Solo información relevante para el equipo. **No escribas diagnósticos.**
4. **Paso 3 · Resumen.** Revisa; con **Editar** puedes corregir cualquier bloque. Toca **Confirmar registro ✓**.
5. Si ya existe un paciente con ese documento, el sistema lo rechaza para no duplicarlo: búscalo en Casos.

## Tomar signos vitales (evaluación)

Justo después del registro, o desde el detalle del paciente con **Registrar evaluación**:

1. **Signos vitales:** pulso, respiración, presión sistólica y diastólica, temperatura, saturación de O₂. **Todos son opcionales**, pero con menos datos la sugerencia es menos confiable.
2. **Nivel de conciencia** y **síntomas observados**; **cuadro principal (síndrome)**; **estado general**; marca **Requiere traslado a centro de salud** si aplica.
3. **Guardar evaluación ✓**. Si no puedes medir ahora, toca **Evaluar después**.
4. El caso queda **Por confirmar** hasta que un médico fije el nivel. Verás la sugerencia del sistema, sus **motivos** y los **avisos** (por ejemplo, datos faltantes).

Con la misma persona puedes registrar **nuevas evaluaciones** cuando cambie su estado: el historial se conserva.

## Casos: buscar y filtrar
- Busca por nombre, apellido o código (P-001).
- Filtra por nivel (rojo, amarillo, verde, negro), **Sin evaluar** o **Por confirmar**.
- Verás «Sin enviar» en lo que aún no llegó al servidor.

## Alertas y riesgo del albergue
- **Alertas:** mira las activas; si notas varios casos con los mismos síntomas en tu albergue, toca **Nueva alerta** (síndrome, nivel y título).
- **Red → Albergues:** abre tu albergue y toca **Registrar factores de riesgo** (calidad del agua, hacinamiento, manejo de desechos). Hazlo cuando algo cambie; después de 72 horas el registro se marca como desactualizado.

## Sin señal
Registra y evalúa normal. Cuando vuelva la red, los envíos salen solos. Mira la franja amarilla para saber qué falta. No cierres sesión con pendientes si puedes evitarlo.

## Buenas prácticas
- Registra **primero lo urgente**: un paciente rojo no espera el papeleo (puedes completar datos después).
- Un paciente, un registro: busca antes de crear.
- Notas cortas y sin diagnósticos.
