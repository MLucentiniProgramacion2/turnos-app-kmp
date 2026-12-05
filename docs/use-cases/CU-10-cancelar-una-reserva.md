# CU-10: Cancelar una reserva

## Objetivo

Que el usuario cancele una reserva confirmada propia, con un motivo opcional, y sepa con certeza si se canceló o si
tiene que revisar.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-10 de turnos), que cancela en la cátedra.

## Disparador

En la pantalla de un proceso `CONFIRMED` (CU-07, abierta desde Mis reservas o al terminar una reserva), el usuario toca
"Cancelar reserva".

## Precondiciones

- Hay sesión (CU-02).
- El proceso está `CONFIRMED` según la última consulta.

## Flujo principal

1. La app abre un diálogo: "¿Cancelar el turno del {fecha} a las {hora} con {profesional}?", un campo "Motivo
   (opcional)" de hasta 500 caracteres y los botones "Cancelar reserva" y "Volver".
2. El usuario toca "Cancelar reserva". El botón se desactiva mientras espera.
3. La app manda `POST /api/reservation-processes/{id}/cancel` con `{ "reason" }`, o **sin cuerpo** si el motivo está
   vacío o en blanco (turnos acepta las dos formas). Apenas termina el pedido, salga como salga, la app borra el
   motivo del estado (DPA-10).
4. Turnos responde `200` con el proceso en `CANCELLED`, con `cancellation.reason` y `cancellation.cancelledAt`.
5. La app cierra el diálogo y muestra el proceso cancelado: "Reserva cancelada", con `cancelledAt`.
6. Al volver a Mis reservas, la lista se recarga (CU-09, paso 7).

## Flujos alternativos

| Respuesta (paso 4) | Qué ve el usuario | Qué pasa después |
| --- | --- | --- |
| `200` con el proceso ya `CANCELLED` (estaba cancelado, o el evento de la cátedra llegó antes) | "Reserva cancelada" | Como el flujo principal: cancelar es idempotente |
| `409 RESERVATION_NOT_CANCELLABLE` | "Esta reserva ya no se puede cancelar" | **Relee el proceso** (DPA-12) y lo muestra. Si sigue `CONFIRMED`, la cátedra dijo que no se puede cancelar: "Revisá Mis reservas en unos minutos" (la convergencia de turnos lo corrige) |
| `404 RESERVATION_PROCESS_NOT_FOUND` | "No encontramos esa reserva" | "Ir a Mis reservas" |
| `400 VALIDATION_ERROR` | "El motivo puede tener hasta 500 caracteres" | Sigue en el diálogo (no debería pasar: el campo tiene límite) |
| `503 CATEDRA_UNAVAILABLE` | "La cátedra no responde. La reserva **no** se canceló" | "Reintentar" en el diálogo (con el motivo vacío: se vuelve a escribir o se cancela sin él) |
| `503 CANCELLATION_OUTCOME_UNKNOWN` | "La cátedra no respondió. **Puede que se haya cancelado**" | "Reintentar" (es seguro) o "Actualizar", que relee el proceso |
| Sin respuesta en 15 s (DPA-07) | Igual que el anterior | Igual que el anterior |
| No se pudo conectar con turnos | "No se pudo conectar con el servicio de turnos. La reserva no se canceló" | "Reintentar" |
| `502 UPSTREAM_INVALID_RESPONSE`, `500 INTERNAL_ERROR` | "No se pudo confirmar la cancelación. Revisá Mis reservas en unos minutos" | Relee el proceso. Un `500` puede ser una cancelación aplicada que turnos no pudo guardar: converge sola |
| `401` | CU-03 (sesión vencida) | — |

- **"No se canceló" contra "puede que se haya cancelado":** es la distinción que hace turnos con sus dos `code`. Si no
  llegó a conectar con la cátedra, es seguro que no; si conectó y no respondió, no se sabe. La app no la borra.
- **Reintentar es seguro:** cancelar algo ya cancelado responde `200` con su estado, sin volver a pedirle nada a la
  cátedra (CU-10 de turnos, 4a).
- **Por qué "Actualizar" no aclara enseguida:** releer el proceso (CU-08 de turnos) lee solo lo local, que sigue
  `CONFIRMED` hasta que llega `AppointmentCancelled` o converge Mis reservas. Por eso la app no relee sola antes de
  mostrar el "puede que se haya cancelado" (DPA-07); "Actualizar" queda para que el usuario mire un rato después.
- **El estado en el `409`:** el cuerpo trae `processStatus`, el estado **local** del proceso (su `status` es el `409` de
  `problem+json`). La app no lo necesita: relee el proceso, que trae ese mismo estado local y además todo lo que la
  pantalla necesita para redibujarse (DPA-12).
- **El motivo y los reintentos:** el motivo se borra del estado **después de cada pedido**, salga bien o mal, igual que
  el teléfono (DPA-10): turnos lo trata como dato personal (no va a su log ni a su `toString()`). Si el resultado es
  "no sabemos" o hay que reintentar, el usuario lo vuelve a escribir o reintenta sin motivo, que turnos acepta.

## Postcondiciones

- **De éxito:** el proceso está `CANCELLED` en turnos y en la cátedra, y la app lo muestra así.
- **De resultado desconocido:** la app no afirma nada; el usuario reintenta o actualiza. Si se canceló, turnos converge
  por el evento de la cátedra o por Mis reservas.
- **De fallo:** la reserva sigue `CONFIRMED`.

## En la app (MVVM)

- **View:** el diálogo vive en `ReservationProcessScreen` y se muestra según el estado del ViewModel.
- **ViewModel:** `ReservationProcessViewModel` (el mismo de CU-07), con `cancelDialog` en el estado (abierto, motivo,
  `isCancelling`, error) y las funciones `onCancelRequested()`, `onReasonChanged(text)`, `onCancelConfirmed()`,
  `onCancelDismissed()` y `onRefresh()`.
- **Model:** `ReservationApiService.cancel(id, reason)`. El `toString()` del pedido no muestra el motivo.
- **Tests del ViewModel:** `200`, `200` ya cancelado, `409 RESERVATION_NOT_CANCELLABLE` con relectura,
  `503 CATEDRA_UNAVAILABLE` contra `503 CANCELLATION_OUTCOME_UNKNOWN` (mensajes distintos), sin respuesta y sin
  conexión.

## Decisiones del proyecto

- **DPA-07:** "no sabemos" se muestra como tal y reintentar es seguro; la app no consulta sola antes.
- **DPA-12:** después de `RESERVATION_NOT_CANCELLABLE` se relee el proceso.
- **DPA-10:** el motivo no va al log ni a un `toString()`, y se borra del estado después de cada pedido, sin
  excepciones.

## Respaldo en las consignas

- Enunciado §5.14: cada usuario cancela una reserva propia confirmada.
- Enunciado §7: la cancelación es uno de los resultados que la solución contempla.
- Enunciado §8: repetición de una operación por timeout o respuesta perdida.
- Enunciado §9 y §11: cancelación de una reserva propia, sin acceso cruzado.
- Contrato §18.4: un timeout no prueba que la operación falló.
- [CU-10 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-10-cancelar-reserva-propia.md)
  y su [contrato REST](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#cu-10-cancelar-una-reserva-propia)
  (DPT-05, DPT-19, DPT-23).
