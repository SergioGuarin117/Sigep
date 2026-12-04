# Manual · Director de IPS / Hospital

**Tu trabajo:** que la red sepa, con datos al día, **cuánta capacidad tiene tu hospital**: camas, medicamentos e insumos, y personal.
Pestañas: **Inicio · Alertas · Red · Equipos · Reportes**. Lee antes [lo que es igual para todos](README.md).
El coordinador debe **asignarte tu IPS**: solo puedes editar la tuya.

## Qué puedes y qué no

| Puedes | No puedes |
|---|---|
| Editar **camas, inventario y personal de tu IPS** | Editar otra IPS |
| Ver la capacidad de **todos los hospitales** (solo lectura) y el riesgo de los albergues | **Ver datos de pacientes**: no tienes la pestaña Casos ni acceso a los registros individuales |
| Ver la **matriz demanda vs. capacidad** y las recomendaciones que **involucran a tu IPS** | Aprobar o rechazar recomendaciones (lo hace el coordinador) |
| Reportes de la red: resumen y alertas | Exportar casos |
| Ver alertas | Crear ni cambiar alertas |

## Red → Hospitales
Cada hospital muestra su **semáforo** (verde, amarillo, rojo) y los motivos:
- **Rojo:** alguna cama al 90 % o más (o UCI/urgencias llenas), o no queda personal de un perfil.
- **Amarillo:** camas al 75 % o más, ítems bajo el mínimo, o menos del 25 % del personal disponible.
- **Verde:** sin alertas. *Sin datos* si nunca se registró nada.

Abre **tu hospital** (los demás se ven pero no se editan):
1. **Camas:** por tipo (general, UCI, urgencias) toca el tipo, indica **total** y **ocupadas** y **Guardar**. Las ocupadas no pueden superar el total. **Agregar tipo** para uno nuevo.
2. **Inventario crítico:** medicamentos e insumos con su **cantidad** y **stock mínimo**. Por debajo del mínimo se marca. Toca un ítem para editarlo; **Agregar** para uno nuevo. (Quitar un ítem se hace hoy por la API: `DELETE /api/ips/{id}/inventario/{itemId}`.)
3. **Personal de salud:** por perfil (por ejemplo, médicos, enfermería), **total** y **disponibles** (no pueden superar el total). Toca un perfil para editarlo o **Agregar** uno nuevo.

**Actualiza en cuanto algo cambie** (ingresa o sale un paciente, llega un lote, cambia un turno): el semáforo y la matriz de toda la red dependen de lo que registras. Los datos de capacidad son lo que usa la matriz para recomendar traslados y reparto.

## Matriz y recomendaciones (desde Inicio)
Ves la demanda de camas de los albergues frente a lo disponible en cada IPS (balance: **suficiente**, **ajustado**, **déficit**), y las recomendaciones del sistema que te mencionan, como origen de un excedente o destino de un faltante. La decisión final es del coordinador; si una recomendación no es viable para tu hospital, díselo para que la rechace.

## Reportes
**Resumen de situación** de la red y **alertas**, en pantalla, texto, PDF y exportación CSV/JSON (anónimos). No incluyen casos individuales.

## Equipos
Lista de equipos de la respuesta (despliegue por albergue). Hoy se guarda **en este teléfono**, sin compartirse con otros dispositivos.

## Privacidad
No ves pacientes ni sus datos: es intencional (mínimo privilegio). Si por tu trabajo necesitas un dato clínico, pídelo al médico de triage o al coordinador.
