# Informe final · SIGEP

**Plataforma de Coordinación de Emergencias Médicas, Censo Epidemiológico Posdesastre y Analítica Predictiva con IA**

Equipo: estudiantes de la asignatura (repositorio `SergioGuarin117/sigep`). Periodo: 30 de septiembre al 4 de diciembre de 2026.

## 1. Resumen

SIGEP es una aplicación **Android nativa** (Kotlin + Jetpack Compose) con un backend **Node.js/Express**, base de datos
**PostgreSQL + PostGIS** y un servicio de IA en **Python/FastAPI**, todo orquestado con Docker Compose. Permite que, después de un desastre,
cinco perfiles trabajen sobre la misma información: el brigadista censa y toma signos vitales en campo (incluso sin conexión),
el médico confirma el triage, el administrador de albergue cuida su albergue, el director de IPS mantiene la capacidad de su hospital y el
coordinador municipal ve la red completa y decide el reparto de recursos.

El trabajo se hizo en **25 ramas** (de la 0 a la 24), cada una integrada por Pull Request. El sistema cubre las seis funcionalidades del
documento guía; las diferencias y limitaciones se explican con franqueza en las secciones 3 y 7.

## 2. Qué se construyó

| Componente | Qué es | Tamaño aproximado |
|---|---|---|
| `android/` | App: 19 archivos de vista (pantallas y componentes), controladores y modelos MVC, caché local y cola de envíos | 10 200 líneas de Kotlin (55 archivos) |
| `backend/` | API REST con 55 operaciones, JWT, roles, auditoría y tarea periódica de brotes | 5 800 líneas de JavaScript (85 archivos) |
| `ai-service/` | Triage asistido, detección de brotes y recomendador de recursos | 830 líneas de Python |
| Base de datos | 17 tablas, 2 vistas, tipos enumerados, índices y funciones espaciales (11 scripts) | 456 líneas de SQL |
| Documentación | Alcance, arquitectura, modelo ER, API (+ OpenAPI), IA, seguridad, pruebas, modo sin conexión, 5 manuales | ~1 300 líneas |

Cifras tomadas del repositorio el 4 de diciembre de 2026; son tamaños aproximados, no una medida de calidad.

### Funcionalidades por perfil (resumen)

| Perfil | Principales funciones |
|---|---|
| Brigadista de campo | Registro de afectados con escáner de documento, signos vitales, trabajo sin conexión, alertas y riesgo de su albergue |
| Médico de triage | Revisión de la sugerencia (reglas + IA) y **confirmación del nivel final**, altas, alertas, matriz en lectura |
| Administrador de albergue | Casos y altas de su albergue, factores de riesgo, alertas, reportes de su albergue |
| Director de IPS | Camas, inventario y personal de su hospital; matriz y recomendaciones que lo involucran; sin acceso a pacientes |
| Coordinador municipal | Toda la red, usuarios, matriz, recomendaciones, detección de brotes, reportes y auditoría |

Los manuales paso a paso están en [`docs/manuales/`](manuales/README.md).

## 3. Cumplimiento del alcance

Frente al documento guía (`docs/alcance.md`):

| Requisito | Estado | Detalle |
|---|---|---|
| 1. Autenticación y control de acceso por 5 roles (JWT) | ✅ Completo | Rol vigente leído de la BD en cada petición; límite de intentos; auditoría |
| 2. Censo con OCR: grupos familiares, morbilidades, medicamentos, vacunación | 🟡 Parcial | La **API** cubre todo. La **app** registra pacientes con condiciones previas y lee el documento con OCR en el teléfono (ML Kit, sin internet); no tiene pantallas para grupos familiares ni para cargar listas de morbilidades, medicamentos y vacunas, ni para editar datos de un paciente ya registrado |
| 3. Triage asistido (4 niveles) y factores de riesgo de albergues | ✅ Completo | Reglas explicables + segunda opinión de IA + confirmación médica obligatoria; riesgo por agua, hacinamiento y desechos |
| 4. Motor predictivo de brotes por albergue | ✅ Completo | Exceso de casos (cola de Poisson) + agrupación espacial con PostGIS; alertas de origen IA o manual |
| 5. Capacidad hospitalaria (camas, medicamentos, insumos, personal) | ✅ Completo | Semáforo por IPS; en la app se editan camas, inventario y personal (borrar un ítem solo por API) |
| 6. Dashboard, matriz demanda vs. capacidad, recomendador y exportación CSV/PDF/JSON | ✅ Completo | CSV y JSON por API; PDF generado en el teléfono; recomendaciones con aprobación del coordinador |

Requisitos no funcionales:

| Requisito | Estado |
|---|---|
| Seguridad (Habeas Data, JWT, roles) | ✅ Roles, JWT, auditoría de accesos, límites de uso, cabeceras, mínimo privilegio. Ver `seguridad.md` y sus límites |
| Inferencia < 2 s | 🟡 No se midió formalmente. El backend espera la IA hasta 3 s y, si no responde, guarda la evaluación solo con las reglas |
| Carga rápida con poco ancho de banda | 🟡 Hay paginación, caché local y cola de envíos; **no se midió** el consumo de datos |
| Actualización en tiempo real | 🔴 No hay notificaciones push ni WebSocket: la app consulta al abrir las pantallas y reenvía lo pendiente cada 30 s |
| Solo español | ✅ |

Exclusiones respetadas: sin historia clínica electrónica, **sin IA autónoma** (el médico siempre confirma), sin voz a texto, sin multilenguaje, sin despliegue multirregión.

## 4. Arquitectura

```
 App Android (Compose, MVC)           Backend Node.js (MVC)                  ai-service (FastAPI)
 ┌─────────────────────────┐   HTTPS  ┌──────────────────────────────┐  HTTP  ┌─────────────────────────┐
 │ vista · controlador     │ ───────> │ rutas → middlewares →        │ ─────> │ /triage/predecir        │
 │ modelo (Retrofit, caché,│ <─────── │ controladores → modelos → vistas │ <───── │ /brotes/detectar        │
 │ cola de pendientes)     │   JSON   │ servicios (reglas, riesgo…)  │  JSON  │ /recursos/recomendar    │
 └─────────────────────────┘          └──────────────┬───────────────┘        └─────────────────────────┘
                                                      │ SQL
                                          PostgreSQL + PostGIS
```

- **MVC** en ambos lados (ver `arquitectura-mvc.md`). Los middlewares validan entradas, autentican, autorizan por rol y auditan.
- **La IA es un servicio aparte** y opcional: si cae, el triage sigue con las reglas, las alertas manuales siguen y la matriz sigue; solo la generación de recomendaciones y la detección automática la necesitan.
- **Privacidad por diseño hacia la IA:** el contrato de entrada rechaza cualquier campo extra, de modo que un nombre o documento enviado por error recibe `422`.
- **PostGIS** calcula el albergue vecino, la IPS más cercana y las distancias del reparto.
- **Modo sin conexión:** la app guarda registros y evaluaciones en el teléfono y los envía con una clave de idempotencia para no duplicar (ver `offline.md`).
- **Contrato de la API:** [`openapi.yaml`](openapi.yaml) (55 operaciones) y una prueba automática que falla si alguna ruta del código no está documentada.

## 5. Inteligencia artificial: qué hace y qué no

| Función | Técnica | Qué es y qué no es |
|---|---|---|
| Triage asistido | Reglas clínicas simplificadas (`reglas-v1`) como sugerencia principal + bosque aleatorio (200 árboles) como segunda opinión, con explicación por oclusión | Sugiere y explica; **no decide**. El nivel final lo confirma un médico |
| Detección de brotes | Estadística: exceso de casos frente a lo esperado (cola de Poisson) y agrupación espacial | No es un modelo entrenado; produce indicios para que una persona revise |
| Recomendador de recursos | Reparto voraz de excedentes hacia faltantes (cercanía y prioridad) | Propone; el coordinador aprueba |

**Límites que hay que decir en voz alta:**
- El modelo de triage se entrenó con **datos sintéticos** cuyas etiquetas salen de una escala de puntos parecida a las reglas. Su exactitud (~93 %) se mide contra esos mismos datos: demuestra que aprendió el criterio, **no que acierte con pacientes reales**.
- Las reglas y la IA **no están validadas clínicamente**. Antes de un uso real necesitan datos reales y revisión de profesionales de la salud.
- El puntaje 0–100 es el riesgo esperado según las probabilidades del modelo, no una suma de puntos por signo.
- La detección de brotes pierde fiabilidad con poco historial y no reemplaza la vigilancia epidemiológica.

Detalle técnico: [`ia.md`](ia.md).

## 6. Calidad y seguridad

**Pruebas automáticas** (el 4 de diciembre de 2026):

| Nivel | Cantidad | Qué cubre |
|---|---|---|
| Backend (unitarias) | 109 | Reglas de triage y riesgo, semáforo de IPS, matriz, brotes, reportes, sincronización, seguridad, auditoría y sincronía de OpenAPI |
| Backend (integración) | 27 | Matriz de permisos 17 rutas × 5 roles, tokens manipulados, inyección SQL, cuerpos hostiles, fuerza bruta y auditoría; corren contra un servidor real (se omiten sin `SIGEP_URL`) |
| IA | 92 (+2 omitidas sin FastAPI) | Modelo, brotes, recursos y contrato de entradas |
| Android (JUnit) | 87 | Reglas de alertas, capacidad, matriz, reportes, cola sin conexión, lectura de documento y autenticación |

Además hay un **script de prueba de carga** (`backend/scripts/carga.mjs`, ver `pruebas.md`) y un flujo de **GitHub Actions** para backend, IA y Android.

**Seguridad:** ver [`seguridad.md`](seguridad.md): auditoría de accesos a datos de salud (solo de agregado), límite de intentos de login,
cabeceras seguras, errores sin fugas, JWT fijado a HS256, consultas parametrizadas y mínimo privilegio por rol.

**Lo que no se probó:** la interfaz de Compose no tiene pruebas instrumentadas; no hay cifras de rendimiento de la prueba de carga
(deben medirse en el equipo de despliegue); la integración no corre en CI; la bitácora no tiene una prueba automática del trigger.

## 7. Limitaciones y deuda técnica

Ordenadas por importancia para un uso real:

1. **Validación clínica pendiente** (sección 5). Es lo primero que hay que resolver antes de tocar a una persona real.
2. **Sin cifrado en tránsito propio:** en desarrollo se usa HTTP. En producción hay que poner TLS (proxy inverso) y configurar `trust proxy`.
3. **Sin recuperación de contraseña ni verificación de correo.** Una contraseña olvidada obliga a crear otra cuenta.
4. **Límites de uso en memoria** de un solo proceso; con varias instancias del backend deben moverse a un almacén compartido.
5. **La bitácora es a prueba de la API, no de un administrador de base de datos.** Para protegerla de verdad, la app debe conectarse con un rol de BD que solo pueda `INSERT` y `SELECT` en esa tabla, y la bitácora debe respaldarse fuera del servidor.
6. **La app no cubre todo lo que cubre la API:** grupos familiares, listas de morbilidades/medicamentos/vacunas, edición de datos personales de un paciente, borrado de ítems de IPS, asignación de albergue o IPS a una persona y edición o desactivación de albergues (crearlos sí se puede desde la app, con el rol coordinador).
7. **Los equipos de respuesta se guardan solo en cada teléfono**, sin sincronizarse con el servidor.
8. **Sin actualización en tiempo real** (push/WebSocket) y los envíos pendientes salen solo con la app abierta (no hay servicio en segundo plano).
9. **Sin pruebas de interfaz** ni cifras de rendimiento medidas.
10. **El OCR** depende de la calidad de la foto y puede equivocarse: la app obliga a revisar antes de confirmar, pero no lo verifica contra ninguna fuente.

## 8. Trabajo futuro

- Validar el triage con profesionales y datos reales; calibrar umbrales y reentrenar (`python -m app.entrenar`).
- Pantallas de Android faltantes (grupos familiares, historia clínica, edición de pacientes) y sincronización de equipos.
- Recuperación de contraseña y verificación de correo; TLS y rol de BD de solo agregado para la auditoría.
- Notificaciones push para alertas críticas y envío de pendientes en segundo plano.
- Pruebas instrumentadas de Compose y la integración en CI con PostgreSQL + PostGIS; medir y fijar metas de rendimiento.
- Mapas sin conexión para la zona de operación.

## 9. Proceso de trabajo

- **25 ramas** (de la 0 a la 24), cada una con varios commits pequeños y su Pull Request; ~60 commits en `main` y 30 integraciones. La hoja de ruta está en [`hoja-de-ruta.md`](hoja-de-ruta.md).
- **Regla:** cada rama sale de `main` actualizado y se integra con *merge commit*, para que las ramas dependientes no choquen.
- **Convención:** `tipo(alcance): resumen` en los commits, y nombres de rama `feature/`, `fix/`, `test/`, `docs/`.
- **Calidad:** el CI de GitHub detectó un error de compilación de Android que las pruebas locales no cubrían (un `when` no exhaustivo) y se corrigió en la rama de seguridad. Moraleja: la compilación completa debe correr siempre en CI.
- **Uso de IA generativa en el desarrollo:** buena parte del código y la documentación se escribió con asistencia de Claude (Anthropic), bajo revisión y pruebas del equipo; los commits llevan la marca de coautoría.

## 10. Cómo probar el sistema

1. `backend/.env` con `DB_PASSWORD`, `JWT_SECRET` (largo, ≥ 32 caracteres), `DB_NAME`, `DB_USER`; luego `docker compose up --build`.
2. Abrir `android/` en Android Studio y ejecutar en el emulador (usa `http://10.0.2.2:3000/`); para un celular real ver [`probar-en-celular.md`](probar-en-celular.md).
3. Cuentas de ejemplo (clave `Sigep2026*`): `brigadista@`, `medico@`, `albergue@`, `ips@` y `coordinador@` `sigep.test`. **Solo para desarrollo.**
4. Recorrido sugerido para una demostración:
   1. Brigadista: registrar un afectado y tomar signos vitales (probar también en modo avión).
   2. Médico: ver la sugerencia con sus motivos y la segunda opinión de IA; confirmar el nivel.
   3. Brigadista/administrador: registrar factores de riesgo; con `db/ejemplos/simular-brote.sql` y **Buscar brotes ahora**, ver nacer una alerta.
   4. Director de IPS: actualizar camas de su hospital.
   5. Coordinador: matriz → **Generar recomendaciones** → aprobar; **Reportes** → exportar; **Usuarios** → cambiar un rol; consultar `/api/auditoria`.
5. Pruebas: `cd backend && npm test`, `cd ai-service && python -m pytest`, `cd android && ./gradlew testDebugUnitTest` (más `docs/pruebas.md` para integración y carga).

## 11. Documentos del proyecto

| Documento | Para qué |
|---|---|
| [`alcance.md`](alcance.md) | Alcance según el documento guía |
| [`arquitectura-mvc.md`](arquitectura-mvc.md), [`modelo-er.md`](modelo-er.md) | Arquitectura y modelo de datos |
| [`api.md`](api.md), [`openapi.yaml`](openapi.yaml) | API: guía narrativa y especificación OpenAPI |
| [`ia.md`](ia.md) | Servicio de IA y sus límites |
| [`seguridad.md`](seguridad.md), [`pruebas.md`](pruebas.md) | Seguridad, auditoría y pruebas |
| [`offline.md`](offline.md), [`probar-en-celular.md`](probar-en-celular.md) | Modo sin conexión y prueba en un celular real |
| [`manuales/`](manuales/README.md) | Manuales de los 5 perfiles |
| [`hoja-de-ruta.md`](hoja-de-ruta.md) | Las 25 ramas |
