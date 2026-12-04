# Pruebas

Cuatro niveles. Los tres primeros no necesitan Docker ni red; el de integración y el de carga se corren contra un backend levantado.

| Qué | Dónde | Cómo |
|---|---|---|
| Backend: reglas, validaciones, servicios, seguridad (unitarias) | `backend/test/*.test.js` | `cd backend && npm test` |
| Backend: sincronía de la especificación OpenAPI con las rutas del código | `backend/test/openapi.test.js` | `npm test` (sin servidor) |
| Backend: integración de seguridad contra un servidor real | `backend/test/integracion/seguridad.test.js` | ver abajo (se omiten sin `SIGEP_URL`) |
| IA: modelo, brotes, recursos, contrato de entradas, API | `ai-service/tests/` | `cd ai-service && pip install -r requirements-dev.txt && python -m pytest` |
| Android: reglas puras (JUnit) | `android/app/src/test/` | `cd android && ./gradlew testDebugUnitTest` |
| Carga | `backend/scripts/carga.mjs` | ver abajo |

Todo esto corre solo en GitHub Actions (`.github/workflows/pruebas.yml`) en cada PR: backend, IA y Android.

## Qué cubren las pruebas de seguridad

**Unitarias (`backend/test/seguridad.test.js`)**: límites de intentos (ventana, tope, reinicio por éxito, correo en mayúsculas, rociado de cuentas desde una IP), cabeceras, manejo de errores sin fugas, revisión de configuración, contraseñas de más de 72 bytes, entradas de login con tipos raros, el middleware de auditoría (qué registra, qué no, que no rompa la petición) y los filtros de `/api/auditoria`.

**Integración (`test/integracion/seguridad.test.js`)**, contra el servidor con la BD de ejemplo:

- **Matriz de permisos**: 17 rutas × 5 roles (+ sin token). Cada celda dice si debe dar 200 o 403; si alguien abre una ruta por error, la prueba falla.
- **Escrituras reservadas**: 9 combinaciones de rol y ruta que deben dar 403.
- **Tokens**: firma alterada, sin firma, `alg: none`, secreto ajeno, esquema distinto de `Bearer`.
- **Rol vigente**: un usuario promovido por el coordinador gana acceso **con el mismo token**; al desactivarlo, el token deja de servir y el login falla.
- **Escalada**: el registro público ignora un `rol` enviado.
- **Inyección SQL** en login, parámetros de ruta, filtros y búsqueda; después se comprueba que las tablas siguen intactas.
- **Cuerpos hostiles**: JSON roto (400 sin traza), más de 100 KB (413), tipos equivocados (`{"$ne": null}`), contraseñas gigantes, 404 en JSON.
- **Cabeceras seguras** también en respuestas de error.
- **Fuerza bruta**: tras el tope de fallos llega `429` con `Retry-After`, y el resto de cuentas sigue entrando.
- **Auditoría**: consulta, creación, edición y exportación dejan huella (con usuario, rol, IP, entidad e id); los accesos denegados **no** se registran; filtros y resumen.

### Correr la integración

```bash
cd backend
# límites bajos o altos solo para la prueba (la IP de pruebas no debe bloquearse sola):
LOGIN_MAX_INTENTOS=5 LOGIN_MAX_INTENTOS_IP=500 REGISTRO_MAX_POR_HORA=1000 node index.js
# en otra terminal:
SIGEP_URL=http://localhost:3000 SIGEP_LOGIN_MAX=5 node --test test/integracion/seguridad.test.js
```
Necesita los datos de ejemplo (`db/init/90-datos-ejemplo.sql`, cuentas `*@sigep.test`, clave `Sigep2026*`). Crea un paciente y una cuenta
de prueba por ejecución. Si falla por `429` en el login, espera 15 minutos o reinicia el backend: el límite de intentos es en memoria.

## Prueba de carga

```bash
cd backend
API_MAX_POR_MINUTO=1000000 REGISTRO_MAX_POR_HORA=1000 node index.js      # el tope por IP frena a un solo generador
node scripts/carga.mjs --url http://localhost:3000 --usuarios 20 --duracion 30
node scripts/carga.mjs --url http://localhost:3000 --usuarios 50 --duracion 60 --con-escritura --salida carga.json
```

Simula N operadores concurrentes (cada uno pide, espera la respuesta y sigue) con una mezcla de 5 roles: lecturas del censo,
cola de triage, alertas, riesgo, matriz, reportes (incluido CSV), auditoría y logins; con `--con-escritura` también registra
pacientes `CARGA-n` (bórralos después). Imprime por escenario `n`, media, p50, p95, p99 y máximo; el total en peticiones por segundo; y
**sale con código 1** si el p95 supera `--umbral-p95` (800 ms por defecto) o los errores superan `--umbral-errores` (1 %).
Los tres primeros segundos son de calentamiento y no cuentan.

Cómo leerla: la meta razonable para esta app es que un albergue con 20–50 operadores simultáneos tenga p95 < 800 ms sin errores.
**Mide en el equipo donde vaya a correr el sistema** (los números dependen del hardware, de la BD y de cuántos datos haya);
los resultados de otra máquina no sirven como referencia. Cada acceso a datos de salud escribe una fila de auditoría, y esa
escritura ya está incluida en lo que se mide.

## Lo que NO se prueba (todavía)

- La interfaz de Android (Compose) no tiene pruebas instrumentadas: se prueban las reglas puras y se revisa la pantalla a mano.
- No hay una prueba automática de que el trigger de la bitácora bloquee `UPDATE/DELETE` (se verificó a mano con `psql`; ver `docs/seguridad.md`).
- La integración corre en local, no en CI (necesitaría PostgreSQL + PostGIS en el flujo de GitHub Actions).
