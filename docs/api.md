# API REST (backend)

Base: `http://localhost:3000`. Cuerpos y respuestas en JSON. Los mensajes de
error vienen en `{ "error": "..." }`.

La especificación completa en formato OpenAPI 3 está en [`openapi.yaml`](openapi.yaml) (55 operaciones, con los roles de cada
una en `x-roles`); una prueba automática (`backend/test/openapi.test.js`) falla si una ruta del código no está documentada allí.
Este documento explica las reglas de negocio; la especificación es el contrato exacto.

## Autenticación

| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/api/auth/register` | público | Crea una cuenta con rol `brigadista` |
| POST | `/api/auth/login` | público | Devuelve `token` (JWT, 1 h) y `usuario` |
| GET | `/api/auth/yo` | con token | Datos del usuario autenticado (incluye `albergue_id`, `ips_id`) |

### Registro
Cuerpo: `nombre`, `apellido`, `correo` (formato válido) y `contrasena` (de 6 a 72 bytes). Un `rol` enviado se ignora: siempre es `brigadista`.
Respuestas: `201` creada, `400` datos inválidos, `409` correo ya registrado, `429` demasiados registros desde esa red.

### Login
Cuerpo: `correo`, `contrasena`. Respuestas: `200`, `400`, `401` credenciales incorrectas, `429` demasiados intentos fallidos
(la cabecera `Retry-After` y `reintentar_en_segundos` dicen cuánto esperar).

### Usar el token
Enviar en cada petición protegida: `Authorization: Bearer <token>`.

| Código | Cuándo |
|---|---|
| 401 | Falta el token, es inválido o expiró |
| 403 | El rol del usuario no tiene permiso para esa ruta |

### Códigos y cabeceras comunes

| Código | Cuándo |
|---|---|
| 404 | La ruta no existe (también en JSON) |
| 413 | El cuerpo supera los 100 KB |
| 429 | Se superó un límite de uso (intentos de login, registros o peticiones por minuto); lleva `Retry-After` |
| 500 | Error interno; el mensaje es genérico, sin detalles |

Todas las respuestas llevan cabeceras de seguridad y `Cache-Control: no-store`. Ver `docs/seguridad.md`.

## Gestión de usuarios (solo `coordinador_municipal`)

Todas las rutas exigen token y rol coordinador (`401` sin sesión, `403` con otro rol).

| Método | Ruta | Descripción |
|---|---|---|
| GET | `/api/usuarios` | Lista usuarios con filtros y paginación |
| GET | `/api/usuarios/:id` | Un usuario |
| PATCH | `/api/usuarios/:id` | Cambia rol, asignación o estado de la cuenta |

**Filtros de `GET /api/usuarios`** (todos opcionales): `rol`, `activo` (`true`/`false`),
`q` (busca en nombre, apellido y correo), `limite` (1-200, por defecto 50) y
`desplazamiento` (por defecto 0). Respuesta: `{ total, limite, desplazamiento, usuarios: [...] }`.

**Cuerpo de `PATCH`** (cualquier subconjunto, al menos uno):

| Campo | Valor |
|---|---|
| `rol` | `brigadista`, `medico_triage`, `admin_albergue`, `director_ips`, `coordinador_municipal` |
| `albergue_id` | id de un albergue existente, o `null` para quitarlo |
| `ips_id` | id de una IPS existente, o `null` para quitarla |
| `activo` | `true` / `false` (desactivar impide iniciar sesión) |

Respuestas: `200`, `400` (dato inválido o albergue/IPS inexistente), `403` (intentar
cambiar el propio rol o desactivarse a sí mismo), `404`.

Los usuarios nuevos solo se crean por el registro público (rol `brigadista`); el coordinador
después les cambia el rol. **El rol y el estado se leen de la BD en cada petición**, así que un
cambio aplica de inmediato aunque el usuario tenga un token anterior.

## Albergues (`/api/albergues`)

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/albergues` | cualquier usuario con sesión | Lista albergues. Filtros: `activo=true\|false`, `q` (nombre o dirección) |
| `GET /api/albergues/:id` | cualquier usuario con sesión | Detalle |
| `POST /api/albergues` | `coordinador_municipal` | Crea un albergue |
| `PATCH /api/albergues/:id` | `coordinador_municipal` | Edita cualquier subconjunto de campos |

Cuerpo de `POST` / `PATCH`: `nombre` (obligatorio al crear, único), `direccion`, `capacidad_personas` (entero ≥ 0),
`latitud` y `longitud` (siempre juntas; ambas `null` para quitar la ubicación), `activo`.

Cada albergue trae `personas_alojadas` (pacientes con caso abierto asignados a él) y
`ocupacion_porcentaje` (`null` si la capacidad es 0). Errores: `400` dato inválido, `403`, `404`,
`409` nombre repetido.

### Factores de riesgo del albergue

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/albergues/:id/riesgo` | cualquier usuario con sesión | Riesgo actual calculado con el último registro |
| `GET /api/albergues/:id/factores-riesgo` | cualquier usuario con sesión | Historial (más reciente primero). Paginación: `limite`, `desplazamiento` |
| `POST /api/albergues/:id/factores-riesgo` | `coordinador_municipal`; `admin_albergue` y `brigadista` solo en su albergue | Registra `calidad_agua`, `hacinamiento`, `manejo_desechos` (`bajo\|medio\|alto`, obligatorios), `personas_alojadas` y `observaciones` |
| `GET /api/riesgo/albergues` | cualquier usuario con sesión | Resumen de los albergues activos (alto primero) y `conteo` por nivel |

Cálculo (`services/riesgoAlbergue.js`): bajo = 0, medio = 1, alto = 2 por factor. El hacinamiento sube solo si la
ocupación llega al 80 % (medio) o al 100 % (alto). Nivel **alto** con 2 factores altos o puntaje ≥ 4; **medio** con
1 factor alto o puntaje ≥ 2; **bajo** en otro caso; `sin_datos` si nunca se registró. `desactualizado: true` si el
último registro tiene más de 72 horas. Si no se envía `personas_alojadas`, se guarda la ocupación actual.

## IPS y capacidad hospitalaria (`/api/ips`)

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/ips` | cualquier usuario con sesión | Lista con resumen de camas, ítems bajo el mínimo, personal y `semaforo`. Filtros: `activo`, `q` |
| `GET /api/ips/:id` | cualquier usuario con sesión | Detalle: `camas[]`, `inventario[]` (con `bajo_minimo`), `personal[]` y `semaforo` |
| `POST /api/ips`, `PATCH /api/ips/:id` | `coordinador_municipal` | Crea o edita: `nombre` (único), `nit`, `nivel_atencion` (1-4), `direccion`, `latitud`+`longitud`, `activo` |
| `PUT /api/ips/:id/camas` | coordinador; `director_ips` solo en su IPS | Crea o actualiza `{tipo: general\|uci\|urgencias, total, ocupadas}` |
| `PUT /api/ips/:id/inventario` | ídem | Crea o actualiza `{categoria: medicamento\|insumo, nombre, unidad?, cantidad, stock_minimo?}` |
| `PUT /api/ips/:id/personal` | ídem | Crea o actualiza `{perfil, total, disponibles}` |
| `DELETE /api/ips/:id/inventario/:itemId`, `.../personal/:itemId` | ídem | Elimina el registro |

Los `PUT` son *upsert* (la clave es tipo, categoría+nombre o perfil). `ocupadas` y `disponibles` no pueden superar
`total` (`400`). Semáforo (`services/semaforoIps.js`): **rojo** si alguna cama está al 90 % o más (o UCI/urgencias
llenas) o no queda personal de un perfil; **amarillo** con camas al 75 % o más, ítems bajo el mínimo o menos del 25 %
del personal disponible; **verde** en otro caso; `nivel: null` si no hay datos. Incluye `motivos[]` legibles.

## Censo: grupos familiares y pacientes

Las rutas `/api/grupos-familiares` y `/api/pacientes` las usan `brigadista`, `medico_triage`,
`admin_albergue` y `coordinador_municipal`. El `director_ips` recibe `403`: no ve datos individuales de salud.
Las listas aceptan `limite` (1 a 200, por defecto 50) y `desplazamiento`, y responden `{ total, limite, desplazamiento, ... }`.

### Grupos familiares

| Método y ruta | Qué hace |
|---|---|
| `GET /api/grupos-familiares` | Lista. Filtros: `albergue_id`, `q` (código o zona) |
| `GET /api/grupos-familiares/:id` | Detalle con la lista de `integrantes` |
| `POST /api/grupos-familiares` | Registra un grupo. El `codigo` (`GF-0001`) lo genera el servidor |
| `PATCH /api/grupos-familiares/:id` | Edita |

Campos: `albergue_id`, `zona_afectacion` (para quienes no están en albergue), `latitud` + `longitud`,
`numero_integrantes` (≥ 1, por defecto 1), `observaciones`.

### Pacientes

| Método y ruta | Qué hace |
|---|---|
| `GET /api/pacientes` | Lista. Filtros: `albergue_id`, `grupo_familiar_id`, `cerrado=true\|false`, `q` (nombre, apellido o documento) |
| `GET /api/pacientes/:id` | Detalle con `historia_clinica` |
| `POST /api/pacientes` | Registra un paciente (con historia clínica opcional) |
| `PATCH /api/pacientes/:id` | Edita datos; `cerrado` solo lo cambian médico, administrador de albergue o coordinador |

Campos: `nombres` y `apellidos` (obligatorios), `tipo_documento` + `numero_documento` (juntos; el par es único),
`fecha_nacimiento` (`AAAA-MM-DD`, no futura), `sexo` (`femenino`, `masculino`, `otro`), `tipo_sangre` (`A+` … `O-`),
`telefono`, `gestante`, `condiciones_previas`, `observaciones`, `grupo_familiar_id`, `albergue_id`,
`datos_ocr` (objeto JSON con el texto extraído y su confianza). La respuesta agrega `codigo` (`P-001`),
`nombre_completo` y `edad`. Errores: `400`, `403`, `404`, `409` (documento repetido).

**Reintentos seguros (`Idempotency-Key`).** `POST /api/pacientes` y `POST /api/pacientes/:id/triage` aceptan la cabecera opcional
`Idempotency-Key: <UUID>`. La app la usa para enviar lo que guardó sin conexión: si la respuesta se pierde y reintenta, el
servidor reconoce la clave y devuelve lo ya creado con `200` (y `repetido: true` / `repetida: true`) en vez de duplicarlo.
La clave vale por usuario. Una clave que no es UUID da `400`; la misma clave en otro paciente da `409`. Sin la cabecera todo
funciona como antes. Ver [docs/offline.md](offline.md).

### Historia clínica

Al crear un paciente se pueden enviar las listas `morbilidades`, `medicamentos` y `vacunas` (máximo 30 cada una);
se guardan todas o ninguna. También se agregan una a una:

| Método y ruta | Cuerpo |
|---|---|
| `POST /api/pacientes/:id/morbilidades` | `descripcion` (obligatoria), `codigo_cie10`, `desde` |
| `POST /api/pacientes/:id/medicamentos` | `medicamento` (obligatorio), `dosis`, `frecuencia`, `requiere_suministro` |
| `POST /api/pacientes/:id/vacunas` | `vacuna` (obligatoria), `dosis_numero`, `fecha_aplicacion` |
| `DELETE /api/pacientes/:id/<tipo>/:itemId` | Solo médico, administrador de albergue o coordinador |

## Triage (`/api/pacientes/:id/triage` y `/api/triage`)

El triage usa la escala **verde, amarillo, rojo y negro**. El sistema **sugiere** un nivel con reglas
(`reglas-v1`) y explica por qué; el **nivel final lo confirma un médico**. Mientras no lo confirma,
`pendiente_confirmacion` es `true` y `decision` es `null`.

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `POST /api/pacientes/:id/triage` | brigadista, médico, admin. de albergue, coordinador | Registra una evaluación y calcula la sugerencia. `409` si el caso está cerrado. Acepta `evaluado_en` (ISO 8601): la hora real de los signos si se tomaron sin conexión (máximo 30 días atrás; hasta 24 h al futuro se recorta a «ahora») |
| `GET /api/pacientes/:id/triage` | mismos | Historial de evaluaciones, la más reciente primero |
| `GET /api/triage/pendientes` | médico, admin. de albergue, coordinador | Cola de evaluaciones sin confirmar (la última de cada paciente con caso abierto). Filtro `albergue_id`. Orden: rojo, negro, amarillo, verde |
| `PATCH /api/triage/:id/confirmar` | solo `medico_triage` | Fija `nivel_final`. Una sola vez por evaluación: para corregir se registra una evaluación nueva (`409` si ya estaba confirmada) |

Cuerpo de `POST .../triage` (todos opcionales; los que falten se avisan en `datos_faltantes`):
`frecuencia_cardiaca` (0-300), `frecuencia_respiratoria` (0-100), `presion_sistolica` (0-300),
`presion_diastolica` (0-200, no mayor que la sistólica), `temperatura` (25-45), `saturacion_oxigeno` (0-100),
`conciencia` (`alerta`, `voz`, `dolor`, `inconsciente`), `sintomas` (lista de textos, p. ej. `"Dificultad para respirar"`),
`sindrome` (`febril`, `gastrointestinal`, `respiratorio`, `trauma`, `otro`),
`estado_clinico` (`estable`, `observacion`, `grave`, `critico`), `requiere_traslado`, `notas`.
La edad y si es gestante se toman del registro del paciente.

Respuesta (`evaluacion`): `signos_vitales`, `sintomas`, `sugerencia` (`nivel`, `puntaje` 0-100, `version`,
`confianza`, `motivos` con la regla y su texto, `datos_faltantes`, `avisos`) y `decision`
(`nivel_final`, quién y cuándo confirmó). `GET /api/pacientes` y `GET /api/pacientes/:id` incluyen `triage`
(`nivel_sugerido`, `nivel_final`, `nivel_vigente`, `confirmado`, `sindrome`, `estado_clinico`, `requiere_traslado`) y la lista admite `?nivel=verde|amarillo|rojo|negro`.

### Segunda opinión de la IA (`sugerencia_ia`)

Al registrar una evaluación, el backend consulta el servicio de IA (`ai-service`, ver `docs/ia.md`) y guarda su
respuesta dentro de `explicacion_ia` (sin cambiar la tabla). Cada evaluación trae `sugerencia_ia`:

| Campo | Significado |
|---|---|
| `disponible` | `true` si la IA respondió; si no, `false` con `motivo` (`desactivada`, `sin_conexion`, `tiempo_agotado`, `error_servicio`, `respuesta_invalida` o `no_evaluada` en evaluaciones anteriores) |
| `nivel`, `probabilidades`, `puntaje` | Nivel sugerido por el modelo, probabilidad de cada nivel y riesgo 0-100 |
| `confianza` | `alta`, `media` o `baja` (baja si hay menos de 2 signos vitales) |
| `factores` | Variables que más pesaron: `variable`, `descripcion`, `impacto` |
| `coincide_con_reglas` | `false` si la IA y las reglas sugieren niveles distintos: conviene mirarlo con más atención |

Las reglas siguen siendo la sugerencia principal y el **médico confirma**; si la IA falla, la evaluación se guarda igual.
Al servicio solo viajan datos clínicos (signos vitales, síntomas, edad, gestación, estado y traslado): nunca nombres,
documentos, notas ni identificadores. `GET /api/triage/ia/estado` (médico, admin. de albergue, coordinador) indica si
la IA está disponible y con qué modelo y métricas.

### Reglas (`reglas-v1`)

El nivel es el más grave de las reglas que se activan; los umbrales cambian en menores de 12 años.
Resumen para un adulto:

| Nivel | Se activa con |
|---|---|
| Negro | Inconsciente y sin pulso o sin respiración |
| Rojo | Responde solo al dolor o inconsciente; saturación < 90 %; respiración < 8 o > 30; pulso < 40 o > 140; sistólica ≤ 89; temperatura ≥ 40 o ≤ 35; dificultad para respirar con saturación < 94 %; gestante con 160/110 o más; estado clínico crítico |
| Amarillo | Responde solo a la voz; saturación 90-94 %; respiración 21-30; pulso 111-140 o 40-50; sistólica 90-99 o ≥ 180; temperatura ≥ 38,5; dificultad para respirar, deshidratación o herida visible; diarrea con vómito; menor de 5 o mayor de 64 con fiebre o diarrea; gestante con 140/90 o más; estado grave; requiere traslado |
| Verde | Ninguna regla activada |

Son criterios simplificados de apoyo: deben validarse con el equipo médico antes de un uso real. Con pocos
signos vitales la `confianza` baja y un resultado verde trae un aviso (no descarta gravedad). Pruebas del motor: `npm test`
dentro de `backend/`.

## Alertas epidemiológicas (`/api/alertas`)

Todas las rutas exigen sesión. Una alerta tiene `sindrome`, `nivel` (`moderada|alta|critica`), `estado`
(`evaluacion|seguimiento|intervencion|resuelta`), `origen` (`ia|manual`), `casos_detectados`, la ventana de análisis y,
si la generó la IA, `riesgo_ia` (0 a 1) y un `detalle` con los motivos.

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/alertas` | cualquier usuario con sesión | Lista (las sin resolver y más graves primero). Filtros: `estado`, `nivel`, `sindrome`, `origen`, `albergue_id`, `activas` (true/false), `limite`, `desplazamiento`. Incluye `activas`: conteo sin resolver por nivel |
| `GET /api/alertas/:id` | cualquier usuario con sesión | Detalle (con `detalle.motivos`, `detalle.historial`, etc.) |
| `POST /api/alertas` | `coordinador_municipal`, `medico_triage`; `admin_albergue` y `brigadista` solo con `albergue_id` de su albergue | Crea una alerta **manual**: `sindrome`, `nivel`, `titulo` (obligatorios), `albergue_id`, `casos_detectados`, `descripcion` |
| `PATCH /api/alertas/:id/estado` | `coordinador_municipal`, `medico_triage`; `admin_albergue` solo en su albergue | Cambia el estado `{estado, nota?}`. Queda registrado quién, cuándo y el estado anterior en `detalle.historial`. Reabrir una resuelta: solo el coordinador |
| `GET /api/alertas/deteccion` | coordinador, médico | Estado de la tarea periódica, parámetros, última pasada y estado de la IA |
| `POST /api/alertas/detectar` | `coordinador_municipal` | Ejecuta una pasada de detección ahora. `200` con `creadas`, `actualizadas`, `omitidas`; `503` si la IA no responde; `409` si ya hay una en curso |

**Detección automática de brotes.** Cada `ALERTAS_INTERVALO_MIN` minutos (15 por defecto; `0` la apaga) el backend:
1. cuenta los **casos nuevos** por albergue, síndrome y día (la primera consulta de cada paciente por síndrome; una
   consulta repetida no suma) usando `ZONA_HORARIA` (America/Bogota);
2. calcula con **PostGIS** los albergues vecinos a menos de `ALERTAS_RADIO_KM` (5 km);
3. envía solo esas cifras al `ai-service` (`POST /brotes/detectar`; ver `docs/ia.md`);
4. crea una alerta `origen = ia` por cada brote, o **actualiza** la que siga sin resolver del mismo albergue y síndrome
   (conserva su estado e historial). Si una alerta se resolvió hace menos de 24 h y no hay más casos, no se reabre.

Un candado de PostgreSQL evita que dos pasadas corran a la vez. Si la IA no está disponible no se crean alertas y la
tarea lo reintenta en la siguiente vuelta; las alertas manuales y el resto de la API no se ven afectados.
Variables: `ALERTAS_INTERVALO_MIN`, `ALERTAS_DIAS_BASE` (18), `ALERTAS_DIAS_VENTANA` (3), `ALERTAS_RADIO_KM` (5), `ZONA_HORARIA`.

Para probarlo con datos de ejemplo: `backend/db/ejemplos/simular-brote.sql` (y `limpiar-simulacion.sql` para borrarlos).

## Matriz demanda vs. capacidad (`/api/matriz`) y recomendaciones (`/api/recomendaciones`)

La **matriz** cruza lo que necesitan los albergues con lo que tiene la red asistencial:

- **Demanda de camas.** Cada persona alojada (no cerrada) cuenta con su **última evaluación de triage** de las últimas
  `RECURSOS_HORAS_DEMANDA` horas (48 por defecto): estado `critico` pide cama UCI, `grave` urgencias y `requiere_traslado`
  cama general. La demanda de un albergue se asigna a la **IPS activa más cercana** (PostGIS).
- **Capacidad.** Camas libres por IPS y tipo. Se reserva el 15 % del total (mínimo 1). `balance = libres - demanda`:
  `deficit` si es negativo, `ajustado` si queda por debajo de la reserva y `suficiente` en otro caso (`sin_datos` si no hay camas ni demanda).
- **Inventario y personal.** Cuentan los ítems bajo el stock mínimo y los perfiles con menos del 25 % disponible (o ninguno).
- **Personal para albergues.** Un albergue con alertas activas pide enfermería: 2 por alerta crítica y 1 por alta (máximo 3).

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/matriz` | `coordinador_municipal`, `medico_triage`, `director_ips` | `resumen`, `recursos` (filas municipales: camas por tipo y personal), `ips` (celdas de camas, inventario y personal con su estado) y `albergues` (demanda, IPS asignada y distancia, alertas, personal requerido). IPS y albergues traen `latitud` y `longitud` (o `null`) para dibujar el mapa en la app |
| `GET /api/recomendaciones` | mismos roles (el director solo ve las de su IPS) | Lista (`sugerida` primero). Filtros `estado`, `limite`, `desplazamiento`. Incluye `sugeridas` |
| `POST /api/recomendaciones/generar` | `coordinador_municipal` | Calcula necesidades y excedentes, pide el reparto a la IA y **reemplaza** las `sugeridas`. `200` con `generadas`, `reemplazadas`, `ya_aprobadas`, `sin_cubrir`; `503` si la IA no responde (no se pierde nada); `409` si ya hay una en curso |
| `PATCH /api/recomendaciones/:id/estado` | `coordinador_municipal` | `{estado}`: `aprobada` (desde `sugerida`), `rechazada` (desde `sugerida` o `aprobada`), `ejecutada` (desde `aprobada`). Otra transición: `409`. Guarda quién y cuándo |

Una recomendación indica `tipo` (`cama|medicamento|insumo|personal`), `descripcion` (el recurso), `cantidad`, `origen` y
`destino` (`{tipo: ips|albergue, id, nombre}`) y `justificacion`. Las **aprobadas** que aún no se ejecutan cuentan como
comprometidas: al volver a generar no se piden otra vez. Marcar `ejecutada` solo registra la decisión; las IPS siguen
actualizando su capacidad en `/api/ips`. La matriz funciona aunque la IA esté caída; solo generar necesita la IA.

Para probarlo: `backend/db/ejemplos/simular-saturacion.sql` (y `limpiar-saturacion.sql`).

## Reportes y exportación (`/api/reportes`)

Balance de situación y descarga de datos **anónimos**: nunca incluyen nombres, documentos, teléfonos ni fecha de nacimiento
(solo la edad en años). Los días se cuentan en la zona `ZONA_HORARIA` (por defecto `America/Bogota`).

| Método y ruta | Quién | Qué hace |
|---|---|---|
| `GET /api/reportes/resumen?dias=7` | `coordinador_municipal`, `admin_albergue`, `director_ips` | JSON con `periodo`, `casos` (registrados, activos, cerrados, `nuevos_24h`, `sin_evaluacion`, `en_periodo`, `requieren_traslado` y `por_dia` con un punto por día), `triage_activos`, `sindromes_activos` y `alertas`. `dias` de 1 a 90 (7 por defecto) |
| `GET /api/reportes/casos` | `coordinador_municipal`, `admin_albergue` | Un caso por fila: `numero`, `albergue`, `sexo`, `edad`, `gestante`, `estado`, `nivel` (el confirmado o el sugerido), `sindrome`, `estado_clinico`, `requiere_traslado` y fechas |
| `GET /api/reportes/alertas` | `coordinador_municipal`, `admin_albergue`, `director_ips` | Alertas con `nivel`, `estado`, `sindrome`, `casos_detectados`, `riesgo_ia` y `origen` |

Las exportaciones aceptan `formato=json` (por defecto) o `formato=csv`, y `desde` / `hasta` (`AAAA-MM-DD`, inclusivos).
El alcance depende del rol: el coordinador ve toda la red, el administrador de albergue **solo su albergue** (no puede
pedir otro) y el director de IPS no recibe casos. Cada respuesta es una descarga (`Content-Disposition`) con el total en
`X-Total-Filas`; el tope es de 20 000 filas y, si se alcanza, `X-Exportacion-Truncada: true` (en JSON, `truncado`).

El CSV va en UTF-8 con BOM (Excel lo abre bien), separado por comas y con saltos `CRLF`. Las celdas de texto que empiezan
con `=`, `+`, `-` o `@` se prefijan con una comilla simple para que Excel o Sheets no las ejecuten como fórmula.

El PDF se genera en la app (Android, `PdfDocument`), sin enviar datos a terceros; también se puede compartir como texto.

## Auditoría de accesos (`/api/auditoria`, solo `coordinador_municipal`)

Bitácora de quién consultó, creó, editó o exportó datos de salud. Es de solo lectura: la API no permite modificarla.

| Método y ruta | Qué hace |
|---|---|
| `GET /api/auditoria` | Registros (`id`, `usuario_id`, `usuario`, `correo`, `rol`, `accion`, `entidad`, `entidad_id`, `ip`, `ocurrido_en`), del más reciente al más antiguo. Filtros: `usuario_id`, `accion` (`consulta`, `creacion`, `edicion`, `exportacion`), `entidad`, `entidad_id`, `desde`, `hasta`, `limite`, `desplazamiento`. Responde `{ total, limite, desplazamiento, registros }` |
| `GET /api/auditoria/resumen?dias=7` | Accesos por usuario en los últimos N días (1–365) |

Qué se registra y qué no está en `docs/seguridad.md`.

## Proteger una ruta nueva (para el equipo)

```js
const { verificarToken } = require("../middlewares/authMiddleware");
const { permitirRoles } = require("../middlewares/rolesMiddleware");
const { ROLES } = require("../constants/roles");

// cualquier usuario con sesión
router.get("/albergues", verificarToken, controlador.listar);

// solo ciertos roles
router.post("/albergues", verificarToken,
  permitirRoles(ROLES.COORDINADOR_MUNICIPAL), controlador.crear);
```
Dentro del controlador, `req.usuario` trae `{ id, correo, rol, albergue_id, ips_id }`.

Si la ruta entrega **datos de salud de personas**, agrega la auditoría después de las validaciones y antes del controlador:

```js
const { auditar } = require("../middlewares/auditoria");
router.get("/:id", verificarToken, permitirRoles(...), validarId,
  auditar("consulta", "pacientes"),            // usa :id de la ruta
  controlador.obtener);
router.post("/", ..., auditar("creacion", "pacientes", (req, cuerpo) => cuerpo.paciente.id), controlador.crear);
```
