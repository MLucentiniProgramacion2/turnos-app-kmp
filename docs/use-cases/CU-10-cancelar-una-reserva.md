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
   (opcional)" de hasta 500 caracteres y los botones "Cancelar reserva" y "Volver". Los 500 son unidades UTF-16, la
   misma medida que `@Size` en turnos; un emoji en el borde no se parte. El campo muestra hasta 4 líneas (500 caracteres
   en una sola línea no se leen), así que Enter escribe un salto de línea, que turnos acepta y cuenta dentro de los 500.
   Tocar afuera no cierra el diálogo (se perdería el motivo); "atrás" y "Volver", sí.
2. El usuario toca "Cancelar reserva". El botón se desactiva mientras espera, y también "Volver", el campo y la flecha
   de la pantalla: salir cortaría el pedido sin saber si llegó.
3. La app manda `POST /api/reservation-processes/{id}/cancel` con `{ "reason" }`, sin los espacios de los extremos, o
   **sin cuerpo ni `Content-Type`** si el motivo está vacío o en blanco (turnos acepta las dos formas). Al mandar el
   pedido, antes de la respuesta, la app saca el motivo del estado (DPA-10).
4. Turnos responde `200` con el proceso en `CANCELLED`, con `cancellation.reason` y `cancellation.cancelledAt`.
5. La app cierra el diálogo y muestra el proceso cancelado: "Reserva cancelada", con `cancelledAt`.
6. Al volver a Mis reservas, la lista se recarga (CU-09, paso 7).

## Flujos alternativos

| Respuesta (paso 4) | Qué ve el usuario | Qué pasa después |
| --- | --- | --- |
| `200` con el proceso ya `CANCELLED` (estaba cancelado, o el evento de la cátedra llegó antes) | "Reserva cancelada" | Como el flujo principal: cancelar es idempotente |
| `409 RESERVATION_NOT_CANCELLABLE` | "Esta reserva ya no se puede cancelar" | **Relee el proceso** (DPA-12) y lo muestra. Si sigue `CONFIRMED`, la cátedra dijo que no se puede cancelar: "Revisá Mis reservas en unos minutos", con "Ir a Mis reservas" (es la discrepancia que corrige la convergencia de Mis reservas) |
| `404 RESERVATION_PROCESS_NOT_FOUND` | "No encontramos esa reserva" | "Ir a Mis reservas" |
| `400 VALIDATION_ERROR` | "El motivo puede tener hasta 500 caracteres" | Sigue en el diálogo (no debería pasar: el campo tiene límite) |
| `503 CATEDRA_UNAVAILABLE` | "La cátedra no responde. La reserva **no** se canceló" | "Reintentar" en el diálogo (con el motivo vacío: se vuelve a escribir o se cancela sin él) |
| `503 CANCELLATION_OUTCOME_UNKNOWN` | "La cátedra no respondió. **Puede que se haya cancelado**" | "Reintentar" (es seguro) o "Actualizar", que relee el proceso |
| Sin respuesta en 15 s (DPA-07) | "El servicio de turnos no respondió. **Puede que se haya cancelado**" | Igual que el anterior |
| Un `2xx` que no se puede leer | "El servicio de turnos respondió algo inesperado. **Puede que se haya cancelado**" | Igual que el anterior |
| No se pudo conectar con turnos | "No se pudo conectar con el servicio de turnos. La reserva no se canceló" | "Reintentar" |
| `502 UPSTREAM_INVALID_RESPONSE`, `500 INTERNAL_ERROR` u otro error que la tabla no conoce | "No se pudo confirmar la cancelación. Revisá Mis reservas en unos minutos" | Cierra el diálogo y relee el proceso. Un `500` puede ser una cancelación aplicada que turnos no pudo guardar: converge sola. Ante un error desconocido la app tampoco afirma que no se canceló |
| `401` | CU-03 (sesión vencida) | — |

- **"No se canceló" contra "puede que se haya cancelado":** es la distinción que hace turnos con sus dos `code`. Si no
  llegó a conectar con la cátedra, es seguro que no; si conectó y no respondió, no se sabe. La app no la borra.
- **Resultado incierto** (sin respuesta, un `2xx` ilegible, `CANCELLATION_OUTCOME_UNKNOWN`, `500`, `502` o un error
  desconocido): la app lo marca. Si una relectura ("Actualizar", o la que sigue a un `500` o `502`) la sigue mostrando
  `CONFIRMED`, en lugar del mensaje aparece "Todavía figura confirmada. Si la cancelación llegó a la cátedra, se va a
  ver en Mis reservas en unos minutos", con "Ir a Mis reservas" (que recarga la lista, CU-09 paso 7) y "Actualizar".
  "Cancelar reserva" sigue disponible. El aviso se va con una relectura que muestra otro estado o al mandar otra
  cancelación. Si el usuario cierra el diálogo con "Volver" después de un resultado incierto, el mensaje queda en la
  pantalla con "Actualizar" e "Ir a Mis reservas", para que el estado confirmado no se lea como seguro. Los dos
  botones no son lo mismo: "Actualizar" relee solo lo local de turnos, y Mis reservas converge con la cátedra.
- **El motivo borrado:** si el envío que falló llevaba motivo y el diálogo sigue abierto, debajo aparece "El motivo se
  borró al enviar. Escribilo de nuevo si querés incluirlo". Se va al escribir, al mandar o al cerrar. Con el campo
  vacío, "Reintentar" cancela sin motivo.
- **Reintentar es seguro:** cancelar algo ya cancelado responde `200` con su estado, sin volver a pedirle nada a la
  cátedra (CU-10 de turnos, 4a).
- **Por qué "Actualizar" no aclara enseguida:** releer el proceso (CU-08 de turnos) lee solo lo local, que sigue
  `CONFIRMED` hasta que llega `AppointmentCancelled` o converge Mis reservas. Por eso la app no relee sola antes de
  mostrar el "puede que se haya cancelado" (DPA-07); "Actualizar" queda para que el usuario mire un rato después.
- **El estado en el `409`:** el cuerpo trae `processStatus`, el estado **local** del proceso (su `status` es el `409` de
  `problem+json`). La app no lo necesita: relee el proceso, que trae ese mismo estado local y además todo lo que la
  pantalla necesita para redibujarse (DPA-12).
- **El motivo y los reintentos:** el motivo sale del estado **al mandar cada pedido**, salga bien o mal, igual que el
  teléfono (DPA-10): turnos lo trata como dato personal (no va a su log ni a su `toString()`). Si el resultado es
  "no sabemos" o hay que reintentar, el usuario lo vuelve a escribir o reintenta sin motivo, que turnos acepta.

## Postcondiciones

- **De éxito:** el proceso está `CANCELLED` en turnos y en la cátedra, y la app lo muestra así.
- **De resultado desconocido:** la app no afirma nada; el usuario reintenta o actualiza. Si se canceló, turnos converge
  por el evento de la cátedra o por Mis reservas.
- **De fallo:** la reserva sigue `CONFIRMED`.

## En la app (MVVM)

- **View:** el botón y el diálogo viven en `ReservationProcessScreen` y se muestran según el estado del ViewModel. El
  campo del motivo toma el valor del estado (nunca `rememberSaveable`) y va sin autocorrección, como el teléfono.
- **ViewModel:** `ReservationProcessViewModel` (el mismo de CU-07), con los campos del diálogo en el estado (abierto,
  motivo, `isCancelling`, mensaje, marca de incierto, marca de `409`, motivo borrado, relectura en curso, "todavía
  figura confirmada" y el error de la relectura) y las funciones `onCancelRequested()`, `onReasonChanged(text)`,
  `onCancelConfirmed()`, `onCancelDismissed()` y `onRefresh()`. La relectura es **una** consulta, nunca la periódica de
  CU-07; mandar otra cancelación corta una relectura en curso, así su respuesta vieja no tapa la de la cancelación. El
  `toString()` del estado no muestra el motivo.
- **Model:** `ReservationApiService.cancel(id, reason)`, con un plazo de 15 s (DPA-05). Recorta el motivo y, si queda
  vacío, manda el pedido sin cuerpo. El `toString()` de `CancelReservationRequest` no muestra el motivo.
- **Lógica sin pantalla** (`CancelMessages.kt`): la tabla de errores (`cancelFailure`: mensaje, efecto y si es
  incierto) y la pregunta del diálogo, con test. El límite de 500 usa `limitUtf16` (`core/ui/TextLimits.kt`), la misma
  función que el nombre de la búsqueda (CU-04).
- **Tests del ViewModel:** `200`, `200` ya cancelado, `409 RESERVATION_NOT_CANCELLABLE` con relectura (otro estado o
  todavía `CONFIRMED`), `503 CATEDRA_UNAVAILABLE` contra `503 CANCELLATION_OUTCOME_UNKNOWN` (mensajes distintos), sin
  respuesta y sin conexión, `500`, `502` y un error desconocido, `404` y `401`, el aviso de "todavía figura confirmada",
  cuándo aparece "Ir a Mis reservas" (después de un resultado incierto y de un `409` que sigue confirmado, no mientras
  relee), el del motivo borrado, una relectura en curso que no tapa la cancelación, el límite del motivo y su
  `toString()`.
- **Tests del ApiService** (`MockEngine`): el motivo recortado, sin cuerpo ni `Content-Type` si está en blanco, el `409`
  real con `processStatus`, el token, el plazo y que el motivo no va al log.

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
