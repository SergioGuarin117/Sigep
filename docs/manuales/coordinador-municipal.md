# Manual · Coordinador municipal de salud

**Tu trabajo:** ver toda la red, decidir cómo repartir camas, medicamentos y personal, y administrar quién usa el sistema.
Pestañas: **Inicio · Alertas · Casos · Reportes · Usuarios**; la **Red** y la **matriz** se abren desde Inicio.
Lee antes [lo que es igual para todos](README.md). Tienes el máximo permiso: con él viene responsabilidad sobre datos sensibles.

## Qué puedes
Todo lo de los demás perfiles (excepto **confirmar el triage**, que es solo del médico), y además:

| Función | Dónde |
|---|---|
| Gestionar usuarios: cambiar el rol, activar o desactivar la cuenta | Pestaña **Usuarios** |
| Asignar a una persona su albergue o su IPS | Pestaña **Usuarios** (toca a la persona) |
| Generar, aprobar, rechazar y ejecutar recomendaciones de recursos | **Inicio → matriz** |
| Ejecutar la búsqueda de brotes y reabrir alertas resueltas | **Alertas** |
| Editar camas, inventario y personal de **cualquier** IPS; registrar riesgo en cualquier albergue | **Red** |
| Reportes y exportaciones de **toda la red** (resumen, casos, alertas) | **Reportes** |
| Revisar la **auditoría de accesos** | API `/api/auditoria` (ver abajo) |
| **Crear albergues** (nombre, dirección, capacidad y ubicación opcional) | **Red → Albergues → Nuevo albergue** |
| Editar albergues y crear o editar IPS | API `/api/albergues` y `/api/ips` (ver [api.md](../api.md)) |

## Usuarios (la primera tarea)
Las cuentas nuevas nacen como *Brigadista*. En **Usuarios**:
1. Filtra por perfil o busca por nombre o correo.
2. Toca a la persona: elige su **rol** y **Cuenta activa**.
3. Si el rol es *Brigadista* o *Administrador de albergue*, aparece **Albergue asignado**; si es *Director de IPS*, aparece **IPS asignada**. Elige de la lista, o **Sin asignar** para quitarla.
4. **Guardar.** El cambio aplica **al instante** en el servidor; la persona lo ve la próxima vez que abra la app.

**Por qué importa la asignación.** El brigadista y el administrador de albergue solo pueden registrar factores de riesgo y alertas de *su* albergue, y el director de IPS solo actualiza camas, inventario y personal de *su* IPS. Sin asignación, el servidor se lo niega. El médico de triage y el coordinador no la necesitan. Cada tarjeta de la lista muestra el albergue o la IPS de la persona, o «Sin albergue asignado» / «Sin IPS asignada».

Si la lista de IPS no carga (sin conexión), el selector avisa y puedes reintentar al volver a abrir la pestaña. Al cambiar el rol de alguien, su asignación anterior no se borra; solo se muestra la que corresponde al rol nuevo.

- **Desactivar una cuenta** corta su acceso en el acto (úsalo si se pierde un teléfono o alguien deja el equipo).
- No puedes cambiar tu propio rol ni desactivarte: es para que nunca te quedes sin acceso.
- Asigna **solo los permisos necesarios**: pocos coordinadores, un director por IPS, un administrador por albergue.

## Inicio: el estado de la red
Indicadores de casos activos, alertas activas, equipos y **demanda vs. capacidad**. «Atención prioritaria» resume lo más grave; la ocupación de cada albergue sale en barras.

## Matriz y recomendaciones
1. Abre la **Matriz de recursos**: por IPS y por albergue ves demanda, capacidad y balance (*suficiente*, *ajustado*, *déficit*). Toca una IPS o un albergue para el detalle; el mapa muestra su ubicación.
2. **Generar recomendaciones:** el sistema calcula necesidades y excedentes, y la IA propone el reparto (el más cercano primero, el más prioritario primero). **Reemplaza las que estén «sugeridas»**; las ya aprobadas se conservan.
3. Para cada una: **Aprobar** o **Rechazar** (si está sugerida); después, **Marcar ejecutada** (si la aprobaste) o **Rechazar**. Queda quién decidió y cuándo.
4. Lo que dice **Sin cubrir** es una necesidad para la que ningún centro tiene excedente: requiere **apoyo externo**.
5. Si la IA no está disponible, la matriz funciona igual; solo generar necesita la IA. No se pierde nada.

Las recomendaciones **no se ejecutan solas**: son una propuesta que tú decides y que alguien debe cumplir en el terreno.

## Crear un albergue
1. Abre **Red** y toca la pestaña **Albergues**.
2. Toca **Nuevo albergue** y completa el **nombre** y la **capacidad** (número de personas). La **dirección** y la ubicación son opcionales.
3. Si indicas la ubicación, escribe **latitud y longitud juntas** (por ejemplo, 4.65 y -74.08); sirven para calcular albergues cercanos y para el mapa.
4. Toca **Guardar**. Si ya existe un albergue con ese nombre, la app lo avisa. El albergue nuevo aparece en la lista (sin factores de riesgo hasta que alguien los registre) y ya se puede asignar a un administrador o a un brigadista desde **Usuarios**.

Para cambiar los datos de un albergue ya creado (nombre, capacidad, desactivarlo) se usa por ahora la API.

## Alertas y brotes
- El sistema revisa cada 15 minutos los casos nuevos por albergue y síndrome frente a lo esperado, y crea alertas (**origen IA**) con su explicación. También puedes pedir una revisión inmediata con **Buscar brotes ahora** (en Alertas).
- Gestiona el ciclo: Evaluación → Seguimiento → Intervención → Resuelta. **Solo tú reabres** una alerta resuelta.
- Una alerta de IA es un **indicio estadístico**, no una confirmación epidemiológica: verifícala con el médico y el administrador del albergue.

## Reportes
**Resumen de situación** (período de 1 a 90 días), **PDF** y texto compartible, y exportaciones **CSV/JSON** de casos y alertas de toda la red. Son **anónimos**.
Tope de 20 000 filas por exportación (si se alcanza, se avisa).

## Auditoría: quién vio qué
Cada consulta, creación, edición o exportación de datos de salud queda registrada (quién, qué, sobre qué paciente, desde qué IP, cuándo). Solo tú puedes consultarla:

- `GET /api/auditoria?entidad=pacientes&entidad_id=42&desde=2026-12-01` → ¿quién abrió al paciente 42 este mes?
- `GET /api/auditoria/resumen?dias=7` → accesos por usuario; un usuario con muchísimas consultas distintas merece una pregunta.

La bitácora no se puede modificar ni borrar desde la aplicación. Detalle y límites: [seguridad.md](../seguridad.md).

## Rutina sugerida
1. Inicio de turno: Inicio y alertas; revisa los usuarios nuevos pendientes de asignación.
2. Mediodía: matriz → generar recomendaciones → decidir.
3. Cierre: resumen de situación y exportación para el informe diario.
4. Semanal: resumen de auditoría.
