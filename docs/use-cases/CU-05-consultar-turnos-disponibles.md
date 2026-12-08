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

1. La app abre la semana actual: `from` = hoy y `to` = hoy + 6, con "hoy" en `America/Argentina/Mendoza` (DPA-09),
   calculado con el reloj y nunca con la zona horaria del teléfono.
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
   60: la semana k (de 0 a 8) va de hoy + 7k a hoy + 7k + 6, y la última se recorta (de hoy + 56 a hoy + 60, cinco
   días; no hay semana 9). **Cada cambio de semana vuelve a pedirla**, también si ya se vio: la disponibilidad es una
   foto del momento y la cátedra decide al reservar. Cambiar de semana mientras se carga otra cancela ese pedido: gana
   la última. Las fechas se calculan con el "hoy" de cada pedido: si pasa la medianoche con la pantalla abierta, la
   misma semana corre un día y nunca se pide un `from` pasado.

   **Cada aparición de la pantalla también vuelve a pedir la semana a la vista** (al volver del resumen, "Elegir otro"
   de CU-06, o atrás desde el proceso de CU-07), conservando los días a la vista hasta que llega la respuesta. Hay dos
   excepciones, en las que no pide nada: con un error a la vista (recargar sería un reintento automático, DPA-06; el
   usuario decide con "Reintentar") y con un pedido en curso (se lo deja terminar). Como la aparición se detecta cuando
   la pantalla entra en la composición, **rotar también recarga** la semana.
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
| Un `code` que la tabla no nombra | El mensaje genérico por status del [README](README.md#errores-dpa-04) | "Reintentar" (es una consulta sin efectos) |

- **7a. El turno ya no está libre cuando se reserva:** lo resuelve CU-06 (`409 SLOT_NOT_AVAILABLE`). La disponibilidad
  es una foto del momento.

- **Si Android destruye la actividad** (por ejemplo, con "No conservar actividades" o por falta de memoria), la pila se
  restaura con la disponibilidad arriba, pero su ViewModel es nuevo: vuelve a la semana 0 y la pide de nuevo desde el
  `professionalId` de la pantalla (medido en el issue #9). La semana elegida se pierde; el proceso y la sesión siguen.
  Es la misma limitación de los ViewModels que se documentó en el issue #5.

## Postcondiciones

- La app muestra los turnos libres de una semana y por qué cada día tiene o no tiene turnos. No hay efectos: turnos no
  guarda la agenda ni las ocupaciones.

## El estado de cada día (DPT-25 de turnos)

El estado de cada día lo sumó turnos en su
[issue #19](https://github.com/MLucentiniProgramacion2/turnos-service/issues/19), a pedido del profesor: que el usuario
distinga "no atiende" de "está todo ocupado" (DPT-25). La app muestra el motivo que informa turnos y no lo deduce:
`slots` siguen siendo solo los turnos libres, así que la app no ve los ocupados ni los horarios del profesional.

## En la app (MVVM)

- **View:** `AvailabilityScreen(professionalId)`, apilada en el `Navigator` raíz encima de `MainScreen`. Solo lleva el
  `id`: Voyager guarda la pantalla para restaurarla, y con el `id` alcanza para recargarla. Avisa cada aparición con
  `LaunchedEffect(Unit) { onShown() }`.
- **ViewModel:** `AvailabilityViewModel` con `AvailabilityUiState` (la semana, el profesional, los días, `isLoading`,
  el error con su acción, y las derivadas `canGoPrevious`, `canGoNext` y `noFreeSlotsThisWeek`), `onShown()`,
  `onPreviousWeek()`, `onNextWeek()` y `onRetry()`. La semana se guarda como índice. La carga en curso es un `Job` que
  un cambio de semana cancela. Recibe por constructor un `Clock` (`kotlin.time.Clock`) para calcular "hoy".
  `onSlotSelected(date, slot)` deja el evento de una sola vez `openConfirmation` (el `ChosenSlot`, con el profesional
  de la última respuesta) y la pantalla apila el resumen de CU-06; `onConfirmationOpened()` lo consume.
- **Model:** `ReservationApiService.availability(professionalId, from, to)`. Las fechas y horas del DTO son `LocalDate`
  y `LocalTime` de `kotlinx-datetime` (las horas aceptan `HH:mm` y `HH:mm:ss`). El `status` de cada día es un enum con
  `UNKNOWN` por defecto.
- **Zona de atención:** una sola constante (`ATTENTION_ZONE`, en `core/time`) y `todayInAttentionZone(clock)`. Ningún
  código de la app usa la zona del teléfono para fechas de turnos.
- **Lógica sin pantalla:** el rango de cada semana (`weekOf(today, index)`: hoy + 7k, el recorte en hoy + 60, si hay
  semana anterior o siguiente) es una función pura con tests parametrizados, incluido que no hay semana 9 y que la 8
  tiene cinco días para cualquier "hoy" del año. "Hoy" tiene sus tests con instantes cerca de la medianoche de Mendoza
  (`2026-12-08T02:59:59Z` es el 7/12 y `03:00:00Z` es el 8/12). El texto de cada estado del día y la traducción de
  errores (todas las filas de la tabla) también son funciones puras con su test.
- **La JVM de los tests corre en UTC** (`user.timezone` en `composeApp/build.gradle.kts`): si el código usara por error
  la zona del sistema, los tests de "hoy" fallan en cualquier máquina, también en una que esté en Mendoza. Un test de
  guarda falla si se saca esa configuración.
- **Tests del `ApiService`** con `MockEngine`: el cuerpo real medido, la lectura de `days[].status` con los cuatro
  estados y con uno que la app no conoce, que cae en `UNKNOWN` sin romper la lectura del resto de la respuesta, las
  horas con y sin segundos, los errores con `code` y `Retry-After`, el `401` sin cuerpo, el plazo y la conexión.
- **Tests del ViewModel:** la semana inicial en Mendoza (no en UTC), siguiente y anterior, los dos bordes, el cambio
  rápido de semana, el paso de la medianoche, el aviso "No hay turnos libres esta semana" (sale cuando ningún día es
  `AVAILABLE`, y no sale si alguno lo es), el error con "Reintentar" y los cuatro casos de `onShown()`.

## Decisiones del proyecto

- **DPA-09 (por semanas):** 7 días es el máximo de CU-03 de turnos (DPT-10), así que una semana es un solo pedido y
  el usuario ve de un vistazo qué días tienen lugar. Recorrer los 60 días son como mucho 9 pedidos.
- **DPA-13 (estado del día):** un texto por estado; uno desconocido muestra el texto neutro, así un estado nuevo de
  turnos no rompe la pantalla (lo pide su contrato).
- **DPA-05:** plazo de 20 s, sobre un peor caso de unos 14 s en turnos (catálogo más ocupaciones: 2 s de conexión y 5 s
  de respuesta cada uno, según `catalogo.api.*` y `catedra.api.*` de su `application.yml`).
- **Fechas con `kotlinx-datetime`:** "hoy" en una zona por nombre, sumar días y las fechas y horas del DTO. Con
  `minSdk` 24, Android necesita *core library desugaring* (`desugar_jdk_libs`) para el `java.time` que usa la
  biblioteca por debajo de la API 26. `kotlin.time.Clock` e `Instant` son experimentales en Kotlin 2.2.20: cada archivo
  que los usa lleva `@OptIn(ExperimentalTime::class)`.

## Respaldo en las consignas

- Enunciado §5.8 y §7: construir y presentar los turnos disponibles a partir de horarios y ocupaciones, para la fecha y
  el profesional elegidos.
- Enunciado §8: indisponibilidad del catálogo o de la cátedra informada sin romper la app.
- Contrato §4: fechas `yyyy-MM-dd`; horas `HH:mm` y `HH:mm:ss`.
- Contrato §17: la app pide la disponibilidad y turnos responde los slots libres.
- [CU-03 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-03-consultar-turnos-disponibles.md)
  y su [contrato REST](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#cu-03-turnos-disponibles)
  (DPT-10, DPT-11, DPT-25).
