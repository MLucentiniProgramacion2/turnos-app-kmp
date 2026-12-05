# CU-05: Consultar turnos disponibles

## Objetivo

Que el usuario vea los turnos libres de un profesional, una semana a la vez, y elija uno para reservar.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-03 de turnos), que a su vez consulta la agenda vigente al catálogo y las
  ocupaciones a la cátedra.

## Disparador

El usuario toca un profesional habilitado en la búsqueda (CU-04).

## Precondiciones

- Hay sesión (CU-02).
- La app conoce el `id` del profesional (de la búsqueda).

## Flujo principal

1. La app abre la semana actual: `from` = hoy y `to` = hoy + 6, con "hoy" en `America/Argentina/Mendoza` (DPA-09).
2. La app manda `GET /api/professionals/{id}/availability?from=...&to=...` a turnos.
3. Turnos responde `200` con el profesional (nombre, apellido y categoría), la zona horaria y **todos** los días del
   rango, en orden. Cada día trae su estado (`days[].status`, que dice por qué tiene o no tiene turnos) y sus turnos
   libres (`days[].slots`, ordenados por `startTime`).
4. La app muestra el nombre y la categoría arriba y un bloque por día ("Mar 15/12"). Un día `AVAILABLE` lleva un botón
   por turno ("10:00 – 10:30"). Las horas llegan como `HH:mm:ss`; la app acepta también `HH:mm` y las muestra `HH:mm`.
5. Los demás días muestran un texto según su estado (DPA-13):

   | `status` | Qué muestra el día |
   | --- | --- |
   | `AVAILABLE` | Un botón por turno (paso 4) |
   | `NO_SCHEDULE` | "No atiende este día" |
   | `DAY_OVER` | "Ya no quedan turnos hoy" (solo puede pasar hoy) |
   | `FULLY_BOOKED` | "Sin turnos libres" |
   | Un estado que la app no conoce (`UNKNOWN`) | "Sin turnos disponibles", el texto neutro |

   La app decide por `status`, no por si `slots` está vacío: turnos garantiza que `AVAILABLE` es el único estado con
   turnos. Si ningún día de la semana es `AVAILABLE`, arriba se suma "No hay turnos libres esta semana", para que el
   usuario pase a la siguiente.
6. El usuario puede pasar a la semana siguiente o volver a la anterior. La app no deja ir antes de hoy ni pasar de hoy +
   60: la última semana se recorta (`to` = hoy + 60). **Cada cambio de semana vuelve a pedirla**, también si ya se vio:
   la disponibilidad es una foto del momento y la cátedra decide al reservar.
7. El usuario toca un turno y la app abre el resumen de la reserva (CU-06) con el profesional, la fecha y las horas de
   inicio y fin.

## Flujos alternativos

| Respuesta (paso 3) | Qué ve el usuario | Qué ofrece |
| --- | --- | --- |
| `400 PROFESSIONAL_DISABLED` | "Este profesional ya no está atendiendo" (se deshabilitó después de la búsqueda) | "Volver" |
| `404 PROFESSIONAL_NOT_FOUND` | "El profesional ya no existe" | "Volver" |
| `400 INVALID_DATE_RANGE` | "Revisá la fecha y la hora del teléfono". No debería pasar porque la app arma el rango; pasa si el reloj del teléfono está mal y su "hoy" no coincide con el de Mendoza | "Reintentar" |
| `400 VALIDATION_ERROR` | Mensaje genérico (no debería pasar) | "Volver" |
| `503 CATALOG_UNAVAILABLE` | "No se pudo consultar el catálogo de profesionales. Probá en un rato", con el tiempo si vino `Retry-After` | "Reintentar" |
| `503 CATEDRA_UNAVAILABLE` | "El sistema de turnos de la cátedra no responde. Probá en un rato" | "Reintentar" |
| `502 UPSTREAM_INVALID_RESPONSE`, `500 INTERNAL_ERROR` | El mensaje común del [README](README.md#errores-dpa-04) | "Reintentar" |
| `401` | CU-03 (sesión vencida) | — |
| Sin conexión o sin respuesta (20 s) | "No se pudo conectar con el servicio de turnos" o "El servicio de turnos no respondió" | "Reintentar" |

- **7a. El turno ya no está libre cuando se reserva:** lo resuelve CU-06 (`409 SLOT_NOT_AVAILABLE`). La disponibilidad
  es una foto del momento.

## Postcondiciones

- La app muestra los turnos libres de una semana y por qué cada día tiene o no tiene turnos. No hay efectos: turnos no
  guarda la agenda ni las ocupaciones.

## El estado de cada día (DPT-25 de turnos)

El estado de cada día lo sumó turnos en su
[issue #19](https://github.com/MLucentiniProgramacion2/turnos-service/issues/19), a pedido del profesor: que el usuario
distinga "no atiende" de "está todo ocupado" (DPT-25). La app muestra el motivo que informa turnos y no lo deduce:
`slots` siguen siendo solo los turnos libres, así que la app no ve los ocupados ni los horarios del profesional.

## En la app (MVVM)

- **View:** `AvailabilityScreen(professionalId)`, apilada en el `Navigator` raíz encima de `MainScreen`.
- **ViewModel:** `AvailabilityViewModel` con `AvailabilityUiState` (profesional, semana, días con sus turnos, si puede
  ir atrás o adelante, `isLoading`, error), `onPreviousWeek()`, `onNextWeek()`, `onRetry()` y `onSlotSelected(slot)`,
  que emite el evento de navegación a CU-06. Recibe un `Clock` por constructor para calcular "hoy".
- **Model:** `ReservationApiService.availability(professionalId, from, to)`. El `status` de cada día es un enum con
  `UNKNOWN` por defecto.
- **Lógica sin pantalla:** el rango de cada semana (hoy, hoy + 6, el recorte en hoy + 60, si hay semana anterior o
  siguiente) es una función pura con tests parametrizados, incluidos el cambio de día cerca de la medianoche en
  Mendoza y el recorte de la última semana. La lectura de horas `HH:mm` y `HH:mm:ss` también tiene su test.
- **Tests del `ApiService`** con `MockEngine`: la lectura de `days[].status` con los cuatro estados y con uno que la app
  no conoce, que cae en `UNKNOWN` sin romper la lectura del resto de la respuesta.
- **Tests del ViewModel:** el aviso "No hay turnos libres esta semana" sale cuando ningún día es `AVAILABLE`, y no sale
  si alguno lo es.

## Decisiones del proyecto

- **DPA-09 (por semanas):** 7 días es el máximo de CU-03 de turnos (DPT-10), así que una semana es un solo pedido y
  el usuario ve de un vistazo qué días tienen lugar. Recorrer los 60 días son como mucho 9 pedidos.
- **DPA-13 (estado del día):** un texto por estado; uno desconocido muestra el texto neutro, así un estado nuevo de
  turnos no rompe la pantalla (lo pide su contrato).
- **DPA-05:** plazo de 20 s, sobre un peor caso de unos 14 s en turnos (catálogo más ocupaciones).

## Respaldo en las consignas

- Enunciado §5.8 y §7: construir y presentar los turnos disponibles a partir de horarios y ocupaciones, para la fecha y
  el profesional elegidos.
- Enunciado §8: indisponibilidad del catálogo o de la cátedra informada sin romper la app.
- Contrato §4: fechas `yyyy-MM-dd`; horas `HH:mm` y `HH:mm:ss`.
- Contrato §17: la app pide la disponibilidad y turnos responde los slots libres.
- [CU-03 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-03-consultar-turnos-disponibles.md)
  y su [contrato REST](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#cu-03-turnos-disponibles)
  (DPT-10, DPT-11, DPT-25).
