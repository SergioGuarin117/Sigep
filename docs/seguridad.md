# Seguridad y auditoría

Qué protege SIGEP, cómo, y **qué límites tiene**. Los datos de salud de personas damnificadas son sensibles
(Ley 1581 de 2012, *Habeas Data*): el sistema aplica mínimo privilegio, deja huella de cada acceso y no manda
datos personales a la IA ni a los reportes.

## Auditoría de accesos a datos de salud

Cada acceso **concretado** (respuesta 2xx) a datos de salud queda en la tabla `auditoria_accesos`:
quién (`usuario_id`), qué hizo (`accion`), sobre qué (`entidad`, `entidad_id`), desde dónde (`ip`) y cuándo (`ocurrido_en`).

| Acción | Cuándo se registra | Entidad |
|---|---|---|
| `consulta` | Listar u obtener pacientes, grupos familiares, historial de triage, cola de pendientes | `pacientes`, `grupos_familiares`, `evaluaciones_triage` |
| `creacion` | Registrar un paciente, un grupo familiar o una evaluación de triage | ídem (con el id creado) |
| `edicion` | Editar un paciente o grupo, agregar o quitar historia clínica, confirmar un nivel de triage | ídem |
| `exportacion` | Descargar el reporte de casos (CSV o JSON) | `evaluaciones_triage` |

Decisiones de diseño:

- **Se registra al terminar la respuesta**, y solo si fue exitosa. Un intento denegado (403) o inválido (400) no es un acceso a datos; queda en el log del servidor, no en la bitácora.
- **Nunca rompe la petición**: si la bitácora falla, el error va al log del servidor y el usuario recibe su respuesta.
- **No guarda contenido**: ni nombres, ni documentos, ni cuerpos de petición. Solo el id del registro tocado, para poder reconstruir "quién vio al paciente 42".
- Un listado se registra con `entidad_id` vacío (no hay un registro único). El *reporte resumen* es agregado y anónimo: no se audita.
- **Solo de agregado** (`db/init/10-auditoria.sql`): un trigger impide `UPDATE`, `DELETE` y `TRUNCATE`. Única excepción: al eliminar un usuario, la clave foránea pone `usuario_id` en `NULL` y no cambia nada más.
- La API **no tiene** rutas para modificar ni borrar la bitácora.

### Consultarla (solo `coordinador_municipal`)

| Método y ruta | Qué hace |
|---|---|
| `GET /api/auditoria` | Registros, del más reciente al más antiguo. Filtros: `usuario_id`, `accion`, `entidad`, `entidad_id`, `desde`, `hasta` (`AAAA-MM-DD`, en la zona `ZONA_HORARIA`), `limite` (1–200, 50 por defecto) y `desplazamiento`. Responde `{ total, limite, desplazamiento, registros }` con nombre, correo y rol de quien accedió |
| `GET /api/auditoria/resumen?dias=7` | Accesos por usuario en los últimos N días (1–365): `accesos`, `consultas`, `creaciones`, `ediciones`, `exportaciones`, `pacientes_distintos` y `ultimo_acceso`. Sirve para detectar consultas masivas |

Ejemplo, ¿quién abrió al paciente 42 este mes?
`GET /api/auditoria?entidad=pacientes&entidad_id=42&desde=2026-12-01`

### Aplicarla en una base que ya existe

La tabla ya existía desde el modelo inicial; lo nuevo (índices y triggers) es idempotente:

```bash
docker compose exec -T postgres psql -U "$DB_USER" -d "$DB_NAME" < backend/db/init/10-auditoria.sql
```
En una base nueva se aplica sola con el resto de `db/init/`.

## Defensas de la API

| Riesgo | Defensa | Dónde |
|---|---|---|
| Acceso sin permiso | JWT (HS256 fijado, sin aceptar `none`) + rol **leído de la BD en cada petición** (un cambio de rol o una baja aplican al instante, no al expirar el token) + `permitirRoles` por ruta + alcance por albergue | `authMiddleware`, `rolesMiddleware`, `validarReportes`… |
| Escalada de privilegios | El registro público siempre crea `brigadista`; ignora un `rol` enviado en el cuerpo. Solo el coordinador cambia roles | `usuarioModel`, `usuarioRoutes` |
| Fuerza bruta de contraseñas | Se cuentan solo los intentos **fallidos**: 10 por correo+IP y 100 por IP en 15 min → `429` con `Retry-After`. Un acierto reinicia el contador de esa cuenta | `limitarLogin` |
| Enumeración de cuentas | El login compara siempre contra un hash (también si el correo no existe) para que el tiempo de respuesta no delate cuentas; el mensaje de error es el mismo | `authController` |
| Spam de cuentas | 20 registros por hora por IP | `limitarRegistro` |
| Abuso general / denegación | 1 200 peticiones por minuto por IP; cuerpo JSON de hasta 100 KB (`413` si lo supera) | `limitarPeticiones`, `express.json` |
| Inyección SQL | Todas las consultas son parametrizadas (`$1…`); los nombres de tabla y columna que se interpolan salen de listas fijas, nunca de la entrada; ids y filtros se validan como enteros/fechas/enumeraciones antes de llegar al modelo | `models/`, `validar*.js` |
| Contraseñas | bcrypt (costo 10); mínimo 6 y máximo 72 bytes (bcrypt ignora el resto) | `validarAuth` |
| Navegador / proxies | `X-Content-Type-Options`, `X-Frame-Options: DENY`, `Content-Security-Policy: default-src 'none'`, `Referrer-Policy: no-referrer`, `Cache-Control: no-store` (nada de datos de salud en cachés), HSTS si la petición llegó por HTTPS; se oculta `X-Powered-By` | `cabecerasSeguras` |
| Fuga de información en errores | Los errores salen como JSON genérico; nunca la traza, SQL ni rutas. 404 en JSON para rutas desconocidas | `manejarErrores` |
| Configuración débil | El servidor **no arranca sin `JWT_SECRET`** y avisa si es corto (< 32) o de ejemplo | `configSegura` |
| Datos personales hacia la IA | El contrato del servicio de IA prohíbe campos extra: un nombre o documento enviado por error recibe `422` | `ai-service/app/esquemas.py` |
| Datos personales en reportes | Las exportaciones son anónimas (sin nombre, documento, teléfono ni fecha de nacimiento) y neutralizan fórmulas de Excel | `reportes` |

Variables de entorno (opcionales) para ajustar los límites: `CUERPO_MAX`, `LOGIN_MAX_INTENTOS`,
`LOGIN_MAX_INTENTOS_IP`, `LOGIN_VENTANA_MIN`, `REGISTRO_MAX_POR_HORA`, `API_MAX_POR_MINUTO`. Detrás de un proxy: `TRUST_PROXY`.

## Límites que conviene conocer

Esto es un proyecto académico; no está listo para producción sin revisar lo siguiente:

1. **Los contadores de límite viven en memoria** de un solo proceso (se reinician al reiniciar el servidor y no se comparten entre varias instancias). Con más de una instancia hay que moverlos a un almacén compartido (p. ej. Redis).
2. **La IP que se registra es la de la conexión.** Detrás de un proxy inverso (como el de Render) hay que poner `TRUST_PROXY` con el número de proxies (`1` en Render); sin eso, todos los usuarios parecerían una sola IP y compartirían el límite. Con valor `0` (por defecto) no se confía en `X-Forwarded-For`, así que nadie puede falsear su IP desde fuera.
3. **La bitácora es a prueba de la API, no de un administrador de la BD.** Quien sea dueño de la tabla o superusuario puede desactivar los triggers. Para una protección real, la app debe conectarse con un rol de BD que solo tenga `INSERT` y `SELECT` sobre `auditoria_accesos`, y la bitácora debe respaldarse fuera del servidor.
4. **El token (1 h) vive en el dispositivo.** Si roban el teléfono, el token sirve hasta que expire o el coordinador desactive la cuenta (esto último corta el acceso al instante). La app no cifra su caché local de pendientes más allá del aislamiento de Android.
5. **No hay cifrado en tránsito propio**: en desarrollo se usa HTTP. En un despliegue real hay que poner TLS (proxy inverso; Render lo da) y entonces el HSTS entra solo. Ver [`despliegue.md`](despliegue.md).
6. **No hay CORS**: la app nativa no lo necesita. Si algún día se agrega un cliente web, hay que definirlo explícitamente.
7. **Sin verificación de correo ni recuperación de contraseña**; la contraseña no se compara con listas de claves filtradas.
8. La IA se entrena con datos sintéticos y **no está validada clínicamente** (ver `docs/ia.md`); no es un tema de seguridad informática pero sí de seguridad del paciente.
