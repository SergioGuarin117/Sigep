# Manual · Administrador de albergue

**Tu trabajo:** que tu albergue funcione de forma segura: personas bien atendidas, riesgo sanitario controlado y información al día.
Pestañas: **Inicio · Alertas · Casos · Equipos · Reportes**. Lee antes [lo que es igual para todos](README.md).
El coordinador debe **asignarte tu albergue**: casi todo lo que sigue se limita a él.

## Qué puedes y qué no

| Puedes | No puedes |
|---|---|
| Ver y registrar casos, evaluar triage, corregir datos | Confirmar el nivel final de triage (es del médico) |
| Dar de alta o reabrir casos | Ver o editar otros albergues |
| Registrar factores de riesgo **de tu albergue** | Editar camas, inventario o personal de hospitales |
| Crear alertas y **cambiar su estado** en tu albergue | Reabrir una alerta ya resuelta |
| Reportes **solo de tu albergue**: resumen, casos y alertas (CSV y JSON; resumen en PDF/texto) | Ver la matriz de recursos ni gestionar usuarios |

## Inicio
Muestra casos activos, alertas activas, equipos en campo, y la **ocupación de los albergues** (barra de color: verde < 70 %, ámbar desde 70 %, rojo desde 90 %). Revisa «Atención prioritaria»: las alertas más graves y los pacientes de triage inmediato.

## Casos
Igual que el brigadista (ver [brigadista.md](brigadista.md)) y además puedes **cerrar** casos con **Dar de alta** (y **Reabrir caso** si fue un error). Mantén al día quién está alojado: la **ocupación** de tu albergue sale de los pacientes con caso abierto, así que **cerrar las altas a tiempo** mantiene correcta la ocupación, el riesgo de hacinamiento y la demanda de camas de la red.

## Riesgo sanitario
En **Alertas** y en la ficha del albergue verás el riesgo (bajo, medio, alto). Se calcula con los factores que registras: **calidad del agua, hacinamiento y manejo de desechos**. El hacinamiento sube solo cuando la ocupación llega al 80 % (medio) o 100 % (alto). Registra los factores **cuando algo cambie** y al menos cada 72 horas: pasado ese tiempo se marca *desactualizado*.

## Alertas
- Las genera el sistema (por exceso de casos) o las creas tú con **Nueva alerta**.
- Para gestionarlas: **Cambiar estado** (Evaluación → Seguimiento → Intervención → **Marcar como resuelta**), con una nota. Queda el historial.

## Equipos
Lista los equipos de la respuesta y su albergue. Toca un equipo para **desplegarlo, reasignarlo o retirarlo a reserva**.
> Limitación actual: los equipos se guardan **en este teléfono**; no se comparten con otros dispositivos.

## Reportes
- **Resumen de situación**: casos (registrados, activos, nuevos en 24 h, sin evaluación, que requieren traslado), triage de los activos, síndromes y alertas del período. Puedes **compartirlo como texto** o generar el **PDF**.
- **Exportar** casos y alertas en **CSV** (abre en Excel) o **JSON**. Siempre **anónimos** y limitados a tu albergue. Necesita conexión.
- Cada exportación queda registrada en la auditoría.

## Rutina sugerida
1. Al empezar el turno: revisa Inicio y las alertas.
2. Durante el día: cierra altas, atiende lo «Por confirmar» con el médico.
3. Al cierre: registra los factores de riesgo y descarga el resumen.
