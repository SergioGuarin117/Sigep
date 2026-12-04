# Manuales de usuario de SIGEP

SIGEP es la app (Android) con la que se coordina la atención de personas afectadas por un desastre: censo en campo,
triage asistido, alertas de brotes, capacidad hospitalaria y reportes. Hay **cinco perfiles**; cada uno ve solo lo que necesita.

| Perfil | Manual | Qué hace en una frase |
|---|---|---|
| Brigadista de campo | [brigadista.md](brigadista.md) | Registra afectados y toma sus signos vitales en el terreno |
| Médico de triage | [medico-triage.md](medico-triage.md) | Revisa la sugerencia del sistema y **confirma** el nivel de triage |
| Administrador de albergue | [admin-albergue.md](admin-albergue.md) | Cuida su albergue: casos, riesgo sanitario, alertas y reportes |
| Director de IPS / Hospital | [director-ips.md](director-ips.md) | Mantiene al día camas, inventario y personal de su hospital |
| Coordinador municipal | [coordinador-municipal.md](coordinador-municipal.md) | Ve toda la red, decide el reparto de recursos y gestiona usuarios |

## Lo que es igual para todos

### Entrar
1. Abre SIGEP, escribe tu **correo y contraseña** y toca iniciar sesión.
2. **Crear cuenta** (botón en la pantalla de inicio de sesión): nombre, apellido, correo y contraseña de **6 a 72 caracteres**. La cuenta nueva nace como
   *Brigadista*. Para otro perfil, o para que te asignen un albergue o una IPS, pídelo al **coordinador municipal**.
3. La sesión dura **1 hora**. Si vence, la app te devuelve al inicio de sesión; si había envíos pendientes, **se conservan**.
4. Tras varios intentos fallidos aparece «Demasiados intentos. Espera X minutos»: es una protección; espera y vuelve a intentar.
5. Para salir: ícono de **Ajustes** (engranaje) de la barra superior → **Cerrar sesión**.

### Qué pestañas ves

| Perfil | Pestañas de la barra inferior |
|---|---|
| Brigadista | Inicio · Alertas · Casos · Red |
| Médico de triage | Inicio · Alertas · Casos · Red |
| Administrador de albergue | Inicio · Alertas · Casos · Equipos · Reportes |
| Director de IPS | Inicio · Alertas · Red · Equipos · Reportes |
| Coordinador municipal | Inicio · Alertas · Casos · Reportes · Usuarios (la Red y la matriz se abren desde Inicio) |

La app cabe en 5 pestañas, así que cada perfil ve las suyas. Si te falta una, no es un error: tu perfil no la usa.

### Niveles de triage

| Nivel | Significa | Qué hacer |
|---|---|---|
| **Rojo** | Riesgo vital inmediato | Atención ya y, si hace falta, traslado |
| **Amarillo** | Urgente, puede esperar poco | Valoración médica pronto |
| **Verde** | Leve | Atención de rutina |
| **Negro** | Sin signos vitales o fallecido | Protocolo del puesto |

El sistema **sugiere** un nivel con reglas clínicas y una segunda opinión de IA, y explica por qué. **Solo un médico confirma el nivel final.**
Mientras no lo confirme, el caso aparece como *Por confirmar*. La sugerencia es una ayuda, no un diagnóstico: con pocos signos
vitales la confianza baja, y un «verde» con datos incompletos no descarta gravedad.

### Trabajar sin señal
Sin conexión puedes **registrar pacientes y tomar signos vitales**: quedan guardados en el teléfono (aparecen como *Sin enviar*) y
se envían solos al volver la red, en orden y sin duplicarse. Arriba verás una franja amarilla con lo pendiente y el botón
**Enviar ahora**. Si el servidor rechaza algo (por ejemplo, un documento repetido) queda marcado con el motivo y puedes **descartarlo**.
Sin conexión **no** se calcula el nivel de triage (lo calcula el servidor al recibir la evaluación) y no se puede confirmar
un nivel ni consultar reportes. Al cerrar sesión con envíos pendientes la app te avisa. Detalle técnico: [offline.md](../offline.md).

### Privacidad (importa de verdad)
- Los datos de salud son **sensibles** (Ley 1581 de 2012). Úsalos solo para atender a la persona; no tomes capturas ni los compartas por chat.
- **Cada consulta o cambio a datos de pacientes queda registrado** a tu nombre (quién, qué, cuándo, desde dónde). El coordinador puede revisarlo.
- Los reportes y exportaciones son **anónimos**: sin nombres, documentos ni teléfonos.
- Si pierdes el teléfono, avisa al coordinador para que **desactive tu cuenta**: el acceso se corta al instante.
- No compartas tu contraseña; cada persona usa su cuenta.

### Cuando algo falla

| Ves | Qué significa | Qué hacer |
|---|---|---|
| «No se pudo conectar con el servidor» | Sin red o servidor caído | Sigue trabajando: lo registrado se envía después |
| «Correo o contraseña incorrectos» | Datos mal escritos | Revisa mayúsculas y espacios. **Aún no existe recuperación de contraseña**: si la olvidaste, hay que crear una cuenta nueva con otro correo y pedirle al coordinador que te asigne el perfil (y que desactive la anterior) |
| «Demasiados intentos» | Bloqueo temporal por seguridad | Espera el tiempo indicado |
| La sesión expiró | Pasó 1 hora | Entra de nuevo; no pierdes lo pendiente |
| «No tienes permiso» | Tu perfil no puede esa acción | Pide al coordinador el perfil adecuado |
| Un paciente «Sin enviar» que no sale | Aún sin red, o el servidor lo rechazó | Toca la franja amarilla: allí está el motivo |
