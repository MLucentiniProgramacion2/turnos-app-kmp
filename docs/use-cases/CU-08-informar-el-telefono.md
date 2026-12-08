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
   cumple, "El teléfono no es válido" y no manda nada; lo escrito queda en el campo para corregirlo.
2. La app **saca el teléfono del estado** (DPA-10) y manda `POST /api/reservation-processes/{id}/phone` con
   `{ "phoneNumber" }` **tal como lo escribió** el usuario: la normalización que vale es la de turnos.
3. Turnos responde `202 Accepted` con el proceso, normalmente en `PHONE_SUBMITTED` (o más avanzado, si el resultado ya
   llegó).
4. La app muestra el proceso y CU-07 sigue consultando hasta el resultado.

Mientras el envío está en curso, el campo está vacío y deshabilitado, "Enviar" está desactivado con un indicador y
debajo dice "Enviando el teléfono...". La consulta periódica de CU-07 **se pausa** (la que estaba en curso se descarta)
y se reanuda con la respuesta: así una respuesta vieja no vuelve a mostrar el formulario.

## Flujos alternativos

En todos los casos, **el teléfono salió del estado al mandar el pedido**, sin excepciones (DPA-10): si hay que
reenviarlo, el usuario lo vuelve a escribir. El mensaje de cada fila se ve debajo del formulario y se va al mandar otro
teléfono o cuando la consulta periódica trae otro estado del proceso (el resultado de un envío vale para el estado en
que se mandó). El formulario sigue al estado del proceso, como en CU-07.

| Respuesta (paso 3) | Qué ve el usuario | Qué pasa después |
| --- | --- | --- |
| `400 INVALID_PHONE_NUMBER` | "El teléfono no es válido" | Sigue en el formulario |
| `400 VALIDATION_ERROR` | "El teléfono no es válido" (más de 40 caracteres; la app lo frena antes) | Sigue en el formulario |
| `409 PHONE_NOT_REQUESTED` | "Todavía no se pidió el teléfono" | Sigue consultando; el formulario vuelve cuando el estado lo pida |
| `409 PHONE_ALREADY_SUBMITTED` | "El teléfono ya se envió. Esperando la confirmación..." | Sigue consultando |
| `409 RESERVATION_PROCESS_CLOSED` | El mensaje del estado que traiga la relectura | **Relee el proceso en el momento** (DPA-12) y lo muestra; si es final, deja de consultar |
| `409 RESERVATION_EXPIRED` | "Venció el tiempo para enviar el teléfono", con el texto de 3f de CU-07, sin la cuenta regresiva | El formulario **no vuelve más**, aunque la cuenta todavía mostrara tiempo. Relee el proceso en el momento y sigue consultando hasta que turnos lo cierre o hasta el corte de CU-07 |
| `404 RESERVATION_PROCESS_NOT_FOUND` | "No encontramos esa reserva" | "Ir a Mis reservas"; deja de consultar |
| `503 PHONE_SUBMISSION_UNCONFIRMED` | "No se pudo confirmar el envío. Escribilo de nuevo para reenviarlo" | Sigue consultando: el proceso no cambió en turnos |
| Sin respuesta en 20 s (DPA-07) | "No sabemos si llegó. Escribilo de nuevo para reenviarlo" | Sigue consultando: la consulta periódica puede mostrar el resultado antes de que haga falta reenviarlo |
| No se pudo conectar | "No se pudo conectar con el servicio de turnos. El teléfono no se envió. Escribilo de nuevo" | Sigue consultando |
| `500 INTERNAL_ERROR` | "El teléfono se envió, pero hubo un error al registrarlo. Esperá el resultado" | Sigue consultando: el proceso avanza cuando llegue el resultado |
| `401` | CU-03 (sesión vencida) | — |
| Otro status o `code` (un `400` sin `code`, un `403`, un `5xx` sin su `code`) | El mensaje común según el status (DPA-04) | Sigue consultando |

- **Reenviar es seguro** (DPA-07). Si el primer envío había llegado y turnos lo guardó, el reenvío responde
  `409 PHONE_ALREADY_SUBMITTED`. Si llegó a la cátedra pero turnos no confirmó, la cátedra procesa los dos y gana el
  primer resultado (CU-06 de turnos, 6a).
- **3a. El estado en el `409 RESERVATION_PROCESS_CLOSED`:** el cuerpo trae el estado del proceso en `processStatus` (su
  `status` es el `409` de `problem+json`). La app no lo necesita: relee el proceso, porque para redibujar la pantalla
  hace falta el proceso entero, no solo el nombre del estado (DPA-12).
- **3b. Rechazo de la cátedra:** llega por Kafka, no en esta respuesta. CU-07 ve `PHONE_REJECTED` en una consulta y
  vuelve a mostrar el formulario con el motivo; este caso se repite, con un evento nuevo, mientras no pase `expiresAt`.
- **3c. El tiempo y el formulario (decisión mixta):** con la cuenta regresiva en cero, el formulario sigue a la vista
  mientras el estado lo pida, con "El tiempo para completar la reserva parece haber terminado. Podés intentar enviarlo
  igual." El reloj informa y el servidor decide: turnos acepta el teléfono solo si `now.isBefore(expiresAt)`
  (`ReservationProcess.canSubmitPhone`), y si ya pasó responde `409 RESERVATION_EXPIRED` sin cerrar el proceso. Desde
  ese `409` el formulario no vuelve, también con el reloj del teléfono atrasado (la cuenta mostraba tiempo).

**La app pierde el envío:**

- **3d. El usuario sale con el "atrás" del sistema durante el envío, o Android destruye la actividad:** el envío se
  cancela en la app sin saber si llegó a turnos (el ViewModel y su `viewModelScope` se pierden). Cómo se recupera el
  usuario: al volver a abrir el proceso (con "Ver la reserva en curso" de CU-06, o desde Mis reservas con CU-09), el
  formulario vuelve si turnos sigue en `PHONE_REQUESTED`, y reenviar es seguro: si el primer envío se guardó, turnos
  responde `409 PHONE_ALREADY_SUBMITTED`; si llegó a la cátedra sin guardarse (6a y 7b del CU-06 de turnos), gana
  el primer resultado (DPT-05). La flecha "atrás" de la pantalla queda deshabilitada mientras hay un envío en curso,
  así la pantalla no ofrece esa salida. Que la pantalla deje de verse sin salir (otra encima, segundo plano o rotar) no
  cancela el envío.

## Postcondiciones

- **De éxito:** el teléfono quedó publicado en la cátedra y el proceso está en `PHONE_SUBMITTED` o más avanzado. La app
  ya no lo tiene en memoria.
- **De fallo:** el proceso no cambió (salvo el `500`, en el que se publicó). Mientras no pase `expiresAt`, el usuario
  puede volver a enviarlo.
- **Resultado desconocido:** la app no afirma nada; la consulta periódica muestra lo que pase.

## En la app (MVVM)

- **View:** el formulario vive en `ReservationProcessScreen` y se muestra según `showPhoneForm` del estado. El campo
  toma el valor del estado (nunca `rememberSaveable`, DPA-10), con el teclado de teléfono y "Enviar" en el teclado.
- **ViewModel:** `ReservationProcessViewModel` (el mismo de CU-07), con `phone`, `isSubmittingPhone`, `phoneMessage` y
  `phoneDeadlinePassed` en el estado, las derivadas `showPhoneForm`, `canSubmitPhone` y `timeNotices` (los avisos del
  tiempo de 3c y de 3f de CU-07), y las funciones `onPhoneChanged(text)` y `onSubmitPhone()`. El envío corre en
  `viewModelScope` y sigue si la pantalla deja de verse (cortarlo dejaría sin saber si llegó); la consulta se reanuda
  al terminar solo si la pantalla se ve. Mientras hay un envío en curso, la flecha "atrás" está deshabilitada
  (`canLeave`; el "atrás" del sistema sigue andando: ver 3d). El `toString()` del estado no muestra el teléfono.
- **Model:** `ReservationApiService.submitPhone(id, phoneNumber)`, con un plazo de 20 s (`Timeouts.PHONE`, DPA-05: el
  peor caso de turnos es de unos 13 s, comprobar el topic de la cátedra y esperar la confirmación del envío). El
  `toString()` del pedido (`SubmitPhoneRequest`) no muestra el teléfono.
- **Lógica sin pantalla:**
  - la validación es una función pura (`isValidPhone`), con la regla de `PhoneNumber.of` de turnos: los espacios son
    los de `\s` de Java escritos uno por uno y los dígitos son `[0-9]`, porque en Android `\s` y `\d` también aceptan
    caracteres Unicode que turnos rechaza;
  - la tabla de flujos alternativos es otra (`phoneSubmitFailure`): status y `code` → mensaje y efecto (seguir,
    releer, vencido, no existe o sesión vencida).
- **Tests:** la validación con tests parametrizados (espacios, guiones, paréntesis, puntos, `+` inicial y en el
  medio, 6, 7, 15 y 16 dígitos, espacio duro, dígitos no latinos y 40 y 41 caracteres); todas las filas de la tabla;
  y en el ViewModel, con el reloj virtual: el `202` con el teléfono fuera del estado al mandar y la consulta pausada,
  una consulta en curso que se descarta, el teléfono inválido que no se manda, el rechazo y el reenvío, cada fila de
  la tabla (el teléfono se fue y su efecto), el mensaje que se va al cambiar el estado, la cuenta en cero con el
  formulario, el `409 RESERVATION_EXPIRED` con la cuenta todavía corriendo, rotar o ir a segundo plano durante el
  envío, y el `toString()`. Con `MockEngine`: la ruta, el cuerpo tal como se escribió, el token, el plazo, el
  `409 RESERVATION_PROCESS_CLOSED` real (con `processStatus`) y que el teléfono no va al log.
- **Medido en el emulador (issue #9):** un teléfono inválido no se mandó (turnos siguió en `PHONE_REQUESTED`); el
  ficticio se mandó, el campo quedó vacío y la reserva se confirmó a los 9 s. Revisión del logcat después de la
  prueba: 0 apariciones del teléfono, la contraseña, `eyJ`, `Authorization`, `Bearer` e `id_token`, en todos los
  buffers y en el proceso de la app. El rechazo de la cátedra, "Enviando el teléfono..." (el `202` llegó en menos de
  un segundo) y los errores de la tabla quedan probados solo con tests.

## Decisiones del proyecto

- **DPA-10:** el teléfono no va a ningún log ni `toString()`, y sale del estado al mandar el pedido, sin excepciones.
  Reescribirlo cuesta segundos frente a los 10 minutos del hold.
- **Decisión mixta del vencimiento (3c):** el reloj del teléfono informa (la cuenta regresiva) y turnos decide (el
  `409 RESERVATION_EXPIRED`).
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
