# CU-06: Reservar un turno

## Objetivo

Que el usuario revise el turno elegido y pida la reserva. Turnos crea el hold y lo confirma inicialmente en la cátedra
en un solo pedido (DPT-03), y la app pasa a seguir el proceso (CU-07).

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-04 de turnos), que valida con el catálogo y crea y confirma el hold en la
  cátedra.

## Disparador

El usuario toca un turno libre en la disponibilidad (CU-05).

## Precondiciones

- Hay sesión (CU-02).
- La app conoce el profesional (`id`, nombre y categoría), la fecha y las horas de inicio y fin del turno.

## Flujo principal

1. La app muestra el **resumen**: profesional, categoría, fecha, hora de inicio y de fin, y el aviso "El paciente es el
   titular de la cuenta" (DPT-02: los nombres salen del perfil en turnos; la app no pide la cuenta para esto). Botones
   "Reservar" y "Volver".
2. El usuario toca "Reservar". El botón se desactiva mientras espera: un doble toque no manda dos pedidos (y si se
   colara uno, turnos devuelve el mismo proceso, DPT-17).
3. La app manda `POST /api/reservation-processes` a turnos con `{ "professionalId", "date", "startTime" }`, la hora
   como `HH:mm`. El cuerpo no lleva ningún dato del usuario.
4. Turnos responde `202 Accepted` con el proceso, normalmente en `WAITING_FOR_PHONE_REQUEST`.
5. La app **reemplaza** el resumen por la pantalla del proceso (CU-07) con el `id` recibido. "Atrás" desde el proceso
   vuelve a la disponibilidad, no al resumen.

## Flujos alternativos

**Respuestas que igual llevan al proceso (paso 4):**

- **4a. `200 OK` con un proceso:** el usuario ya tenía un proceso en curso o confirmado **para ese mismo turno** (un
  doble toque, una respuesta perdida, un reintento). La app hace lo mismo que en el paso 5: abre ese proceso.
- **4b. `202` en `HOLD_CREATED`:** la confirmación inicial quedó pendiente en turnos, que la retoma en segundo plano
  (DPT-07). Igual que el paso 5.

**Rechazos** (no hay proceso que seguir). "Qué quedó" es lo que dice el contrato de turnos; un proceso `FAILED` o
`EXPIRED` es final y no impide volver a reservar:

| Respuesta | Qué quedó en turnos | Qué ve el usuario | Qué ofrece |
| --- | --- | --- | --- |
| `409 RESERVATION_IN_PROGRESS` con `processId` | nada | "Ya tenés una reserva en curso para otro turno. Terminala o esperá a que venza" | "Ver la reserva en curso" (abre CU-07 con `processId`) |
| `409 RESERVATION_IN_PROGRESS` sin `processId` | nada | El mismo mensaje. Turnos omite el `processId` si ese proceso terminó justo antes de leerlo | "Ver mis reservas" (CU-09) |
| `409 SLOT_NOT_AVAILABLE` | `FAILED` | "Otra persona tomó ese turno" | "Elegir otro" (vuelve a la disponibilidad y la recarga) |
| `409 RESERVATION_EXPIRED` | `EXPIRED` | "El turno se liberó antes de confirmarse" | "Elegir otro" |
| `400 INVALID_SLOT` | nada, o `FAILED` | "Ese turno ya no es válido: pudo haber empezado o cambiado la agenda" | "Elegir otro" |
| `400 INVALID_DATE_RANGE` | nada | "Esa fecha ya no se puede reservar" | "Elegir otro" |
| `400 PROFESSIONAL_DISABLED` | nada, o `FAILED` | "Este profesional ya no está atendiendo" | "Volver a la búsqueda" |
| `404 PROFESSIONAL_NOT_FOUND` | nada, o `FAILED` | "El profesional ya no existe" | "Volver a la búsqueda" |
| `409 PROFILE_INCOMPLETE` | nada | "Tu nombre o apellido no sirven para reservar" (no debería pasar: el registro exige de 2 a 50 caracteres) | "Volver" |
| `400 VALIDATION_ERROR` | nada | "No se pudo armar la reserva" (no debería pasar) | "Volver" |
| `503 CATALOG_UNAVAILABLE` | nada | "No se pudo consultar el catálogo de profesionales. No se reservó. Probá en un rato", con el tiempo si vino `Retry-After` | "Reintentar" |
| `503 CATEDRA_UNAVAILABLE` | `FAILED` | "El sistema de turnos de la cátedra no responde. No se reservó" | "Reintentar" |
| `502 UPSTREAM_INVALID_RESPONSE` | nada (si fue el catálogo), o `FAILED` con `closing.reason` `CATEDRA_INVALID_RESPONSE` (si fue la cátedra, al crear o al confirmar el hold) | "Un servicio respondió de una forma inesperada. No se reservó" | "Reintentar" |
| `401 USER_NOT_FOUND` o `401` sin cuerpo | nada | CU-03 (sesión vencida) | — |

**Resultado desconocido (DPA-07):**

- **4c. `503 HOLD_OUTCOME_UNKNOWN`:** el proceso quedó `FAILED`, pero no se sabe si la cátedra creó el hold; si lo
  creó, vence solo. "La cátedra no respondió. El horario puede quedar bloqueado unos minutos: te conviene elegir otro".
  Ofrece "Elegir otro".
- **4d. Sin respuesta dentro del plazo (30 s, DPA-05):** "No sabemos si la reserva se inició". Ofrece "Reintentar" y
  "Ver mis reservas". Reintentar es seguro: si la reserva se inició, turnos encuentra el proceso de ese turno antes de
  llamar al catálogo o a la cátedra y lo devuelve con `200` (4a). Si el intento anterior terminó `FAILED` con
  `HOLD_OUTCOME_UNKNOWN`, el reintento no lo encuentra (es final) e intenta de nuevo: si el hold viejo sigue vivo, la
  cátedra lo rechaza y llega `409 SLOT_NOT_AVAILABLE`. En ningún caso se duplica una reserva.
- **4e. `500 INTERNAL_ERROR`:** "Hubo un error al reservar. El horario puede quedar bloqueado unos minutos. Revisá Mis
  reservas". Ofrece "Ver mis reservas". El `detail` de este error avisa a veces que el hold se creó, pero la app no
  decide por `detail`: el mensaje cubre los dos casos.

**Sin conexión:**

- **4f. No se pudo conectar con turnos:** el pedido no llegó. "No se pudo conectar con el servicio de turnos. No se
  reservó" y "Reintentar".

**La app pierde el pedido:**

- **4g. El usuario sale con el "atrás" del sistema durante el pedido, o Android destruye la actividad:** el pedido se
  cancela en la app sin saber si llegó a turnos (el ViewModel y su `viewModelScope` se pierden). Cómo se recupera el
  usuario: si vuelve al resumen (restaurado por Voyager) y reserva de nuevo, turnos devuelve `200` con el mismo
  proceso (DPT-17); si vuelve a la disponibilidad, el turno ya no aparece si se reservó, y al elegir otro recibe `409
  RESERVATION_IN_PROGRESS` con "Ver la reserva en curso" (medido en el issue #9). "Volver" y la flecha del resumen
  quedan deshabilitados mientras hay un pedido en curso, así la pantalla no ofrece esa salida.

## Postcondiciones

- **De éxito:** existe un proceso en turnos y la app lo está siguiendo (CU-07).
- **De fallo:** no hay proceso, o hay uno `FAILED` o `EXPIRED` que no bloquea al usuario.
- **Resultado desconocido:** la app no afirma nada; el usuario reintenta o revisa Mis reservas.

## En la app (MVVM)

- **View:** `ConfirmReservationScreen(slot)`, apilada encima de la disponibilidad. `slot` es un `ChosenSlot` (id,
  nombre y categoría del profesional, fecha y horas de inicio y fin), serializable para que Voyager pueda restaurar la
  pantalla. Al recibir el proceso, la pantalla se **reemplaza** (`replace`) por `ReservationProcessScreen(processId)`.
  Mientras hay un pedido en curso, "Volver" y la flecha quedan deshabilitados: salir cancelaría el pedido sin saber si
  llegó a turnos (el "atrás" del sistema sigue andando: ver 4g).
- **ViewModel:** `ConfirmReservationViewModel` con `ConfirmReservationUiState` (el turno, `isSubmitting`, el error con
  sus acciones y el evento de una sola vez `openProcess`, más la derivada `canReserve`). `onReserve()` sirve para
  "Reservar" y para "Reintentar"; un segundo toque con un pedido en curso o con el proceso por abrir no manda nada.
  `onProcessOpened()` consume el evento. Las acciones de un error las resuelve la pantalla, porque son solo
  navegación: "Elegir otro" y "Volver" son `pop()` (la disponibilidad se recarga al aparecer, CU-05 paso 6), "Ver la
  reserva en curso" reemplaza el resumen por el proceso, y "Ver mis reservas" y "Volver a la búsqueda" piden la
  pestaña con `MainTabRequests` y vuelven a `MainScreen` (`popUntil`).
- **`MainTabRequests`** (en el `AppContainer`): una pantalla de detalle pide una pestaña y `MainScreen` la elige al
  volver a verse. El pedido guarda la sesión en la que se hizo: si se cerró, venció o hay otro login, se descarta.
- **Model:** `ReservationApiService.startReservation(professionalId, date, startTime)`, que manda la hora con
  `formatTime` (`HH:mm`) y devuelve el proceso (por ahora el DTO declara solo el `id`; el resto llega con CU-07). El
  `202` y el `200` llevan a lo mismo. Plazo de 30 s (DPA-05): el peor caso en turnos es el catálogo, crear el hold y
  confirmarlo, cada uno con 2 s de conexión y 5 s de respuesta (unos 21 s).
- **Traducción de errores:** `confirmReservationFailure(error)` es una función pura con la tabla de arriba. Dos casos
  que la tabla no nombra: un `2xx` que no se puede leer es "No sabemos si la reserva se inició" (turnos respondió que lo
  hizo), y un `code` desconocido muestra el mensaje genérico con "Reintentar" (seguro por DPT-17) y "Ver mis reservas".
  Un `500` se trata como 4e con o sin `code`.
- **Tests:** del `ApiService` con `MockEngine` (el cuerpo con la hora `HH:mm` aunque llegue con segundos, el token y
  el plazo; el `202` y el `200` con el proceso real medido; el `409` con `processId`; sin respuesta y sin conexión); de
  la traducción, con todas las filas de la tabla, el `401` y `code` desconocidos; del ViewModel (`202`/`200`, doble
  toque con un solo pedido, `409 RESERVATION_IN_PROGRESS` con y sin `processId`, `503 HOLD_OUTCOME_UNKNOWN`, sin
  respuesta y el reintento con el mismo turno, sin conexión sin reintento automático, y el `401` sin mensaje); y de
  `MainTabRequests` (se atiende una vez, se descarta al cerrarse o vencer la sesión y no pasa a otro login).

## Decisiones del proyecto

- **DPT-03 de turnos:** la revisión es esta pantalla de resumen; no hay un paso de "hold" visible, porque el contrato
  no permite liberar un hold y separarlo no daría una forma real de arrepentirse.
- **DPA-07 (no sabemos):** sin respuesta no es "falló". La app muestra el "no sabemos" y ofrece reintentar; **no
  consulta sola antes**, por estos motivos:
  - en reservar, buscar el turno en Mis reservas es frágil: es una lista paginada y filtrada;
  - el reintento ya es la consulta segura: turnos busca un proceso del mismo turno antes de tocar el catálogo o la
    cátedra (DPT-17), y lo mismo pasa en las otras dos operaciones con efectos (CU-08 y CU-10);
  - así se cumple el contrato §18.4 ("antes de repetir una acción con efectos, consultar o reconciliar con los
    identificadores persistidos"): la reconciliación la hace el backend, que es quien tiene esos identificadores.
- **DPA-06:** nada se reintenta solo.
- **DPA-09:** la hora va como `HH:mm` (turnos rechaza segundos distintos de cero).

## Respaldo en las consignas

- Enunciado §5.9 y §5.10: solicitar el hold y confirmarlo inicialmente por REST.
- Enunciado §7: el usuario selecciona profesional, fecha y horario válido; un hold tiene duración limitada.
- Enunciado §8: repetición de una operación por timeout o respuesta perdida; catálogo no disponible.
- Contrato §17: la app confirma la selección y turnos crea y confirma el hold.
- Contrato §18.4: un timeout no prueba que la operación falló.
- [CU-04 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-04-iniciar-reserva.md)
  y su [contrato REST](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#cu-04-iniciar-una-reserva)
  (DPT-03, DPT-06, DPT-07, DPT-17).
