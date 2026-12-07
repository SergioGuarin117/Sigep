# SIGEP

Sistema de Informacion y Gestion Epidemiologica Posdesastre.
Proyecto universitario: coordinacion de emergencias medicas, censo
epidemiologico posdesastre y analitica predictiva con IA.

## Estructura del repositorio

| Carpeta | Componente | Tecnologia |
|---|---|---|
| `android/` | Cliente movil (frontend) | Kotlin + Jetpack Compose |
| `backend/` | API REST y autenticacion | Node.js (Express) + JWT |
| `ai-service/` | Triage asistido, deteccion de brotes y recomendador de recursos | Python (FastAPI) |
| `docs/` | Documentacion y alcance | Markdown |
| `docker-compose.yml` | Base de datos y backend | PostgreSQL + Docker |
| `render.yaml` | Despliegue en la nube (Render) | Blueprint, ver [`docs/despliegue.md`](docs/despliegue.md) |

El detalle de la organizacion MVC (backend y app) esta en
[`docs/arquitectura-mvc.md`](docs/arquitectura-mvc.md).

El modelo de datos (PostgreSQL + PostGIS) esta en [`docs/modelo-er.md`](docs/modelo-er.md).

Seguridad y auditoria de accesos: [`docs/seguridad.md`](docs/seguridad.md). Pruebas y prueba de carga: [`docs/pruebas.md`](docs/pruebas.md).

API (OpenAPI): [`docs/openapi.yaml`](docs/openapi.yaml). Manuales de los 5 perfiles: [`docs/manuales/`](docs/manuales/README.md). Informe final: [`docs/informe-final.md`](docs/informe-final.md).

## Como ejecutar

### Backend y base de datos
1. Crear `backend/.env` con `DB_PASSWORD`, `JWT_SECRET`, `DB_NAME` y `DB_USER`.
2. Desde la raiz: `docker compose up --build`
3. API en `http://localhost:3000`, PostgreSQL con PostGIS en el puerto `5434`.
4. Si ya tenias la base creada, ejecuta antes `docker compose down -v` para que se apliquen los scripts de `backend/db/init/`.

### App Android
1. Abrir la carpeta **`android/`** en Android Studio (no la raiz del repo).
2. Ejecutar en el emulador. La app llama al backend en `http://10.0.2.2:3000/`.
3. **Celular real** (por ejemplo para escanear documentos): en `android/local.properties` agrega la linea
   `sigep.api.url=http://IP_DEL_PC:3000/` (o `http://localhost:3000/` si usas el cable con `adb reverse tcp:3000 tcp:3000`),
   haz "Sync Now" y ejecuta. Los pasos completos estan en `docs/probar-en-celular.md`.

## Usuarios de prueba (solo desarrollo)

Contrasena para todos: `Sigep2026*`

| Correo | Rol |
|---|---|
| brigadista@sigep.test | Brigadista de campo |
| medico@sigep.test | Médico de triage |
| albergue@sigep.test | Administrador de albergue |
| ips@sigep.test | Director de IPS |
| coordinador@sigep.test | Coordinador municipal |

Las cuentas creadas desde la pantalla de registro quedan como Brigadista.

## Flujo de trabajo
Una rama por funcionalidad, con commits pequenos, integrada a `main`
mediante Pull Request. Ver la hoja de ruta en [`docs/hoja-de-ruta.md`](docs/hoja-de-ruta.md).
