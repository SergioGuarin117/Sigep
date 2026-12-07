# Despliegue en la nube (gratis) con Render

Guía para publicar SIGEP con planes gratuitos, útil para una demo o la sustentación. Sirve para el backend y el servicio de IA.
La app Android no se hospeda: solo se le cambia la URL del servidor.

```
App Android --HTTPS--> sigep-backend (Render) --HTTPS--> sigep-ai (Render)
                              |
                              +--SSL--> PostgreSQL + PostGIS (Neon)
```

> Esta guía se escribió sin poder probar el despliegue real (el entorno de desarrollo no tenía acceso a Render ni a Neon).
> Los nombres de menús y botones de esas plataformas pueden haber cambiado un poco; la lógica y las variables son las del proyecto.

## Qué trae el proyecto para esto

- `render.yaml`: describe los dos servicios (Docker) para crearlos de una vez con **New > Blueprint**.
- El backend acepta `DATABASE_URL` (con SSL activo por defecto) además de las variables `DB_*` de Docker Compose.
- `TRUST_PROXY`: cuántos proxies hay delante del servidor. En Render va en `1` para que los límites de intentos y la auditoría vean la IP real de cada usuario y no la del proxy.

## 1. Base de datos en Neon

1. Crea una cuenta en neon.tech y un proyecto nuevo (región cercana a la de Render; PostgreSQL 16 o superior).
2. Copia la cadena de conexión (**Connection string**). Se ve así: `postgresql://usuario:clave@ep-xxxx.neon.tech/neondb?sslmode=require`.
3. Desde tu computador, con `psql` instalado, ejecuta los scripts en orden (desde la raíz del repositorio):

   ```bash
   URL="postgresql://usuario:clave@ep-xxxx.neon.tech/neondb?sslmode=require"
   for f in backend/db/init/0*.sql backend/db/init/10-auditoria.sql; do
     psql "$URL" -v ON_ERROR_STOP=1 -f "$f" || break
   done
   ```

   Si no tienes `psql`, pega el contenido de cada archivo, en ese orden, en el **SQL Editor** de Neon.
4. `90-datos-ejemplo.sql` crea 5 usuarios de prueba con la contraseña pública `Sigep2026*` (ver README) y albergues de ejemplo.
   Para una demo ejecútalo (`psql "$URL" -f backend/db/init/90-datos-ejemplo.sql`); si la URL va a quedar abierta a otras personas,
   cambia esas contraseñas después o no lo ejecutes y crea tus cuentas desde la pantalla de registro.

Supabase también ofrece PostgreSQL con PostGIS; el procedimiento es igual con su cadena de conexión, pero no lo probamos.

## 2. Servicios en Render

1. Entra a render.com con tu cuenta de GitHub y autoriza el repositorio.
2. **New > Blueprint**, elige el repositorio y la rama con `render.yaml`. Render muestra `sigep-ai` y `sigep-backend`.
3. Te pedirá los valores marcados como secretos del backend:
   - `DATABASE_URL`: la cadena de Neon del paso anterior.
   - `AI_SERVICE_URL`: la URL pública de `sigep-ai` (por ejemplo `https://sigep-ai.onrender.com`). La conoces al crear el servicio; si no, déjalo vacío, despliega y complétalo después en **Environment**.
   - `JWT_SECRET` se genera solo (valor aleatorio largo).
4. Pulsa **Apply**. El primer despliegue tarda unos minutos (la imagen de IA entrena el modelo al construirse).
5. Verifica:
   - `https://sigep-ai.onrender.com/health` responde (estado del servicio de IA).
   - `https://sigep-backend.onrender.com/` responde con el estado del servicio.
   - `https://sigep-backend.onrender.com/api/health/db` confirma que llega a la base.

Sin Blueprint también se puede: **New > Web Service**, *Root Directory* `backend` (o `ai-service`), *Language* Docker, plan Free, y las mismas variables.

### Variables del backend

| Variable | Valor | Notas |
|---|---|---|
| `JWT_SECRET` | aleatorio, 32+ caracteres | obligatoria; sin ella el servidor no arranca |
| `DATABASE_URL` | cadena de Neon | SSL activo y verificado por defecto |
| `AI_SERVICE_URL` | URL de `sigep-ai` | si no responde, el triage sigue solo con reglas |
| `TRUST_PROXY` | `1` | ya viene en `render.yaml` |
| `DB_SSL`, `DB_SSL_VERIFICAR` | `false` | solo si el proveedor lo exige (certificado propio) |
| `DB_POOL_MAX` | `10` (defecto) | bájalo si la base rechaza conexiones |
| límites de seguridad | ver `docs/seguridad.md` | opcionales |

## 3. App Android

En `android/local.properties` (no se sube a GitHub):

```
sigep.api.url=https://sigep-backend.onrender.com/
```

Debe terminar en `/`. Sincroniza Gradle y vuelve a compilar el APK. Al ser HTTPS no hay problemas de tráfico sin cifrar.

## Qué esperar del plan gratis

- **Se duerme.** Cada servicio se apaga tras un rato sin tráfico y la primera petición tarda de 30 a 60 segundos. Abre la URL unos minutos antes de presentar.
  Si el backend despierta antes que la IA, el triage responde solo con reglas (el tiempo de espera a la IA es de 3 s) y la IA vuelve a usarse cuando despierta.
- **Detección de brotes.** La tarea periódica (cada 15 minutos) solo corre mientras el backend está despierto; los contadores de límites también se reinician al dormirse.
- **Límites del plan.** Las cuotas y condiciones de los planes gratuitos cambian; revisa las de Render y de Neon antes de depender de ellos.
- **No es producción.** Hay datos de salud de personas: para uso real faltan respaldos, un plan de pago, revisión de seguridad y cumplimiento de la normativa de datos personales (ver `docs/seguridad.md`).

## Problemas frecuentes

| Síntoma | Causa probable |
|---|---|
| El backend se reinicia al arrancar y el log dice `Falta JWT_SECRET` | falta la variable en **Environment** |
| `DATABASE_URL no es una URL valida` | la cadena está incompleta o con espacios; cópiala de nuevo |
| `self-signed certificate` / `SSL` al conectar | el proveedor usa un certificado propio: `DB_SSL_VERIFICAR=false` |
| `password authentication failed` | clave mal copiada (si tiene símbolos como `@` o `/`, deben ir codificados en la URL) |
| Login responde 429 para todos | `TRUST_PROXY` no está en `1`, así que todos comparten una IP |
| La app no conecta | falta la `/` final en `sigep.api.url` o el servicio está despertando |
