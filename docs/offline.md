# Trabajo sin conexión (caché y envíos diferidos)

En campo la señal falla. La app sigue siendo útil sin internet: lo que el personal registra se guarda en el teléfono y se
envía solo cuando vuelve la conexión, sin duplicar nada.

## Qué funciona sin conexión

| Acción | Sin señal |
|---|---|
| Ver pacientes, alertas, albergues y reportes | Sí: se muestran los últimos datos guardados |
| Registrar un paciente | **Sí**: queda «Sin enviar» y aparece ya en las listas |
| Evaluación de triage (signos vitales) | **Sí**: se guarda con la hora real de los signos |
| Dar de alta, confirmar el nivel (médico), cambiar alertas, matriz, usuarios | No: son decisiones que necesitan al servidor; la app avisa |

El **nivel de triage lo calcula el servidor** (reglas + IA). Sin conexión la app no inventa un nivel: guarda los signos y
muestra «Evaluación sin enviar»; el nivel aparece al enviarla. Con un caso crítico y sin señal, el personal debe seguir
el protocolo clínico normal: la app no sustituye el criterio médico.

## Cómo funciona

1. **Se intenta en línea primero.** Si el servidor responde bien, nada cambia respecto a antes.
2. **Si no hay red o el servidor falla (5xx, 408, 429)** el envío se guarda en la **cola** del teléfono
   (`SharedPreferences`, separada por usuario). Un rechazo claro del servidor (por ejemplo, documento repetido) se avisa
   al momento y no se guarda.
3. **Una franja amarilla** bajo el encabezado cuenta lo pendiente («2 registros y 1 evaluación sin enviar») con el botón
   *Enviar ahora*. Tocarla abre la lista, donde cada elemento se puede descartar.
4. **Salen solos** al abrir la app, cuando el teléfono recupera la red y cada 30 s mientras haya cola (solo con la app abierta).
5. **En orden.** Una evaluación de un paciente que aún no se envió espera a su registro; cuando éste llega, usa su id real.
6. **Sin duplicados.** Cada envío lleva una clave (`Idempotency-Key`, UUID). Si la respuesta se pierde y la app reintenta,
   el servidor devuelve lo que ya guardó (ver `docs/api.md`).
7. **Rechazos.** Si el servidor rechaza un elemento queda marcado con el motivo y la cola sigue con los demás. Un error
   del servidor repetido 5 veces también se marca como rechazado, para no bloquear la cola.
8. **Sin sesión.** Si la sesión expira (401) la cola se conserva: al iniciar sesión de nuevo con el mismo usuario se retoma.

## Cerrar sesión con envíos pendientes

Cerrar sesión borra los datos de pacientes del teléfono, pero **no** la cola cuando la sesión expira sola. Si la persona
cierra sesión a propósito con envíos sin enviar, la app avisa y ofrece *Enviar ahora*, *Salir y borrar* o *Cancelar*.

## Límites conocidos

- Los envíos solo salen con la app abierta (no hay servicio en segundo plano).
- La cola está en el almacenamiento privado de la app, sin cifrar adicionalmente; los datos de salud se tratan como los demás datos locales de la app.
- Una evaluación tardía conserva su hora (`evaluado_en`, máximo 30 días); no reemplaza a otra más reciente ya guardada.
- Dos personas pueden registrar sin conexión al mismo paciente: el segundo envío se rechaza por documento repetido y la
  persona decide qué hacer con él.

## Aplicar el cambio de base de datos sin borrarla

```
docker exec -i sigep-postgres psql -U postgres -d sigep_db < backend/db/init/09-sincronizacion.sql
```
(PowerShell: `Get-Content backend\db\init\09-sincronizacion.sql -Raw | docker exec -i sigep-postgres psql -U postgres -d sigep_db`)
