# CU-08: Informar el teléfono

## Objetivo

Que el usuario mande su teléfono cuando la cátedra lo pide, y otra vez si lo rechaza, mientras el proceso no venza.
Turnos lo publica en la cátedra como `AdditionalInformationSubmitted`.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-06 de turnos), que publica el evento en Kafka.

## Disparador

En la pantalla del proceso (CU-07), con el proceso en `PHONE_REQUESTED` o `PHONE_REJECTED`, el usuario escribe su
teléfono y toca "Enviar".

## Precondiciones

- Hay sesión (CU-02).
- La última consulta de CU-07 mostró el proceso en `PHONE_REQUESTED` o `PHONE_REJECTED`.

## Flujo principal

1. La app revisa el teléfono igual que turnos y la cátedra (contrato §15.5): quita espacios, guiones, paréntesis y
   puntos, y el resultado tiene que cumplir `^\+?[0-9]{7,15}$`. Lo escrito no puede pasar de 40 caracteres. Si no
   cumple, "El teléfono no es válido" y no manda nada.
2. La app manda `POST /api/reservation-processes/{id}/phone` con `{ "phoneNumber" }` **tal como lo escribió** el
   usuario: la normalización que vale es la de turnos.
3. Turnos responde `202 Accepted` con el proceso, normalmente en `PHONE_SUBMITTED` (o más avanzado, si el resultado ya
   llegó).
4. La app **borra el teléfono del estado** (DPA-10), muestra el proceso y CU-07 sigue consultando hasta el resultado.

Mientras el envío está en curso, el botón "Enviar" está desactivado y lo que traiga la consulta periódica no tapa el
formulario.

## Flujos alternativos

En todos los casos, **el teléfono se borra del estado después del pedido**, sin excepciones (DPA-10): si hay que
reenviarlo, el usuario lo vuelve a escribir.

| Respuesta (paso 3) | Qué ve el usuario | Qué pasa después |
| --- | --- | --- |
| `400 INVALID_PHONE_NUMBER` | "El teléfono no es válido" | Sigue en el formulario |
| `400 VALIDATION_ERROR` | "El teléfono no es válido" (más de 40 caracteres; la app lo frena antes) | Sigue en el formulario |
| `409 PHONE_NOT_REQUESTED` | "Todavía no se pidió el teléfono" | Sigue consultando; el formulario vuelve cuando el estado lo pida |
| `409 PHONE_ALREADY_SUBMITTED` | "El teléfono ya se envió. Esperando la confirmación..." | Sigue consultando |
| `409 RESERVATION_PROCESS_CLOSED` | El mensaje del estado que traiga la relectura | **Relee el proceso** (DPA-12) y lo muestra; si es final, deja de consultar |
| `409 RESERVATION_EXPIRED` | "Venció el tiempo para enviar el teléfono" | Relee el proceso y sigue consultando hasta que turnos lo cierre o hasta el corte de CU-07 |
| `404 RESERVATION_PROCESS_NOT_FOUND` | "No encontramos esa reserva" | "Ir a Mis reservas"; deja de consultar |
| `503 PHONE_SUBMISSION_UNCONFIRMED` | "No se pudo confirmar el envío. Escribilo de nuevo para reenviarlo" | Sigue consultando: el proceso no cambió en turnos |
| Sin respuesta en 20 s (DPA-07) | "No sabemos si llegó. Escribilo de nuevo para reenviarlo" | Sigue consultando: la consulta periódica puede mostrar el resultado antes de que haga falta reenviarlo |
| No se pudo conectar | "No se pudo conectar con el servicio de turnos. El teléfono no se envió. Escribilo de nuevo" | Sigue consultando |
| `500 INTERNAL_ERROR` | "El teléfono se envió, pero hubo un error al registrarlo. Esperá el resultado" | Sigue consultando: el proceso avanza cuando llegue el resultado |
| `401` | CU-03 (sesión vencida) | — |

- **Reenviar es seguro** (DPA-07). Si el primer envío había llegado y turnos lo guardó, el reenvío responde
  `409 PHONE_ALREADY_SUBMITTED`. Si llegó a la cátedra pero turnos no confirmó, la cátedra procesa los dos y gana el
  primer resultado (CU-06 de turnos, 6a).
- **3a. El estado en el `409 RESERVATION_PROCESS_CLOSED`:** el cuerpo trae el estado del proceso en `processStatus` (su
  `status` es el `409` de `problem+json`). La app no lo necesita: relee el proceso, porque para redibujar la pantalla
  hace falta el proceso entero, no solo el nombre del estado (DPA-12).
- **3b. Rechazo de la cátedra:** llega por Kafka, no en esta respuesta. CU-07 ve `PHONE_REJECTED` en una consulta y
  vuelve a mostrar el formulario con el motivo; este caso se repite, con un evento nuevo, mientras no pase `expiresAt`.

## Postcondiciones

- **De éxito:** el teléfono quedó publicado en la cátedra y el proceso está en `PHONE_SUBMITTED` o más avanzado. La app
  ya no lo tiene en memoria.
- **De fallo:** el proceso no cambió (salvo el `500`, en el que se publicó). Mientras no pase `expiresAt`, el usuario
  puede volver a enviarlo.
- **Resultado desconocido:** la app no afirma nada; la consulta periódica muestra lo que pase.

## En la app (MVVM)

- **View:** el formulario vive en `ReservationProcessScreen` y se muestra según el estado del ViewModel.
- **ViewModel:** `ReservationProcessViewModel` (el mismo de CU-07), con el campo del teléfono, `isSubmittingPhone` y el
  error del envío en el estado, y las funciones `onPhoneChanged(text)` y `onSubmitPhone()`.
- **Model:** `ReservationApiService.submitPhone(id, phoneNumber)`. El `toString()` del pedido no muestra el teléfono.
- **Lógica sin pantalla:** la normalización y la validación del teléfono son una función pura con tests
  parametrizados (espacios, guiones, paréntesis, puntos, `+` inicial, 6 y 16 dígitos, más de 40 caracteres).
- **Tests del ViewModel:** `202`, teléfono rechazado por la cátedra y reenviado, `409 PHONE_ALREADY_SUBMITTED`,
  `409 RESERVATION_PROCESS_CLOSED` con relectura, `503 PHONE_SUBMISSION_UNCONFIRMED`, sin respuesta, y que el teléfono
  ya no está en el estado después de cada uno.

## Decisiones del proyecto

- **DPA-10:** el teléfono no va a ningún log ni `toString()`, y se borra del estado después del pedido, sin excepciones.
  Reescribirlo cuesta segundos frente a los 10 minutos del hold.
- **DPA-07:** sin respuesta es "no sabemos"; reenviar es seguro y lo decide el usuario.
- **DPA-12:** ante `RESERVATION_PROCESS_CLOSED` se relee el proceso.
- **DPA-04:** `rejection.message` de la cátedra se muestra tal cual (en CU-07).

## Respaldo en las consignas

- Enunciado §5.11: responder el pedido de información adicional.
- Enunciado §7: pasos 4 y 5 del proceso de reserva; el hold no se extiende.
- Enunciado §8 y §9: datos de entrada inválidos; validar en cada límite; no exponer datos personales en logs.
- Contrato §15.5: normalización y formato del teléfono.
- Contrato §15.7 y §17: después de un rechazo se puede mandar otro teléfono hasta `expiresAt`.
- Contrato §18.4: un timeout no prueba que el envío falló.
- [CU-06 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-06-informar-telefono.md)
  y su [contrato REST](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#cu-06-informar-el-teléfono)
  (DPT-04, DPT-05, DPT-19).
