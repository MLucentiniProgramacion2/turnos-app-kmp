# CU-07: Seguir el proceso de reserva

## Objetivo

Que el usuario se entere de lo que pasa con su reserva mientras espera: cuándo la cátedra pide el teléfono, si lo
rechaza y cuál es el resultado final. Todo eso le llega a turnos por Kafka; la app lo ve consultando el estado del
proceso (DPT-04).

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-08 de turnos). Lo que hace cambiar el estado son CU-05, CU-07 y CU-11 de
  turnos.

## Disparadores

- La reserva se inició (CU-06): la app abre esta pantalla.
- El usuario abre un proceso desde Mis reservas (CU-09), o desde "Ver la reserva en curso" (CU-06).
- La pantalla vuelve a verse después de estar tapada o en segundo plano.

## Precondiciones

- Hay sesión (CU-02).
- La app conoce el `id` del proceso.

## Flujo principal

1. La app pide el proceso: `GET /api/reservation-processes/{id}`.
2. La app muestra el turno (profesional, categoría, fecha y hora, desde los datos guardados en el proceso) y lo que
   corresponde al estado:

| Estado | Qué muestra | ¿Sigue consultando? |
| --- | --- | --- |
| `CREATING_HOLD`, `HOLD_CREATED`, `WAITING_FOR_PHONE_REQUEST` | "Reservando el turno..." y la cuenta regresiva hasta `expiresAt` (si ya vino) | sí |
| `PHONE_REQUESTED` | `phoneRequest.message` de la cátedra (o "Ingresá un teléfono para continuar") y el formulario de teléfono (CU-08) | sí |
| `PHONE_SUBMITTED` | "Teléfono enviado. Esperando la confirmación..." | sí |
| `PHONE_REJECTED` | `rejection.message` de la cátedra (o "El teléfono fue rechazado") y el formulario de teléfono vacío (CU-08) | sí |
| Un estado que la app no conoce (`UNKNOWN`) | "Procesando...", sin formulario de teléfono | sí |
| `CONFIRMED` | "Turno confirmado", con `confirmation.confirmedAt`, y el botón "Cancelar reserva" (CU-10) | no |
| `CANCELLED` | "Reserva cancelada", con `cancellation.reason` y `cancellation.cancelledAt` si vinieron | no |
| `EXPIRED` | "La reserva venció sin completarse" | no |
| `INVALID` | "La cátedra anuló la reserva" | no |
| `FAILED` | "No se pudo reservar el turno", con el detalle según `closing.reason` (abajo) | no |

3. Mientras el estado lo pida, la app **vuelve a consultar cada 2 s** y actualiza la pantalla (DPA-08). La cuenta
   regresiva baja cada segundo con el reloj del teléfono.
4. Cuando el estado es `CONFIRMED` o final, la app deja de consultar y muestra el resultado.

`closing.reason` es un código, no un texto para mostrar. La app tiene un mensaje propio para los que conoce y uno
genérico para el resto:

| `closing.reason` | Qué agrega la app |
| --- | --- |
| `HOLD_OUTCOME_UNKNOWN` | "El horario puede quedar bloqueado unos minutos" |
| `SLOT_ALREADY_HELD`, `SLOT_ALREADY_RESERVED` | "Otra persona tomó ese turno" |
| `INVALID_SLOT`, `PROFESSIONAL_DISABLED`, `PROFESSIONAL_NOT_FOUND` | "El turno o el profesional ya no están habilitados" |
| cualquier otro (incluidos los de `EXPIRED` e `INVALID`) | nada: queda el mensaje del estado |

`closing` también puede traer `message`: turnos lo documenta como opcional y **hoy no viene nunca**, porque ninguna
fuente trae un texto sobre el cierre. La app no lo usa: decide por `closing.reason`, como pide el
[contrato](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#el-proceso-de-reserva).

## Flujos alternativos

- **3a. Una consulta falla:** la pantalla muestra un aviso y **sigue consultando** cada 2 s. El aviso dice qué pasó,
  como en DPA-04:
  - no se pudo conectar o no respondió en 5 s: "Sin conexión con el servicio de turnos, reintentando...";
  - turnos respondió con un error (un `5xx`, un `403` o cualquier otro que no sea el `404` de 3b ni el `401` de 3c) o
    con una respuesta que no se puede leer: "El servicio de turnos respondió con un error, reintentando...".

  El aviso se va con la primera consulta que responde. Un error no corta el seguimiento: el corte lo pone el tiempo
  (3d).
- **3b. `404 RESERVATION_PROCESS_NOT_FOUND`:** el proceso no existe o es de otro usuario (turnos responde igual en los
  dos casos, DPT-19). "No encontramos esa reserva" y "Ir a Mis reservas". Deja de consultar.
- **3c. `401`:** CU-03 (sesión vencida).
- **3d. Pasó `expiresAt` + 1 minuto y el proceso sigue en un estado intermedio (o desconocido):** deja de consultar y
  muestra "No recibimos la respuesta a tiempo. Revisá Mis reservas en unos minutos" con "Ir a Mis reservas" (CU-09). El
  proceso lo cierra la reconciliación de turnos (CU-11 de turnos), que espera hasta 10 minutos un proceso con el
  teléfono pendiente.
- **3e. El proceso todavía no tiene `expiresAt`** (solo en `CREATING_HOLD`, antes de que la cátedra cree el hold): no
  hay cuenta regresiva y el corte es a los 12 minutos de abrir la pantalla (un hold dura 10 minutos, más margen).
- **3f. La cuenta regresiva llega a cero** con el proceso todavía intermedio: muestra "Venció el tiempo. Esperando la
  respuesta de la cátedra..." y sigue consultando hasta el resultado o hasta el corte (3d). El vencimiento lo decide la
  cátedra (`AppointmentProcessExpired`), no el reloj del teléfono.
  - **Con el formulario del teléfono a la vista** (`PHONE_REQUESTED` o `PHONE_REJECTED`, CU-08), el formulario sigue
    y el aviso es otro: "El tiempo para completar la reserva parece haber terminado. Podés intentar enviarlo igual."
    El reloj del teléfono puede estar adelantado o atrasado; el que decide es turnos
    (`ReservationProcess.canSubmitPhone`: acepta el teléfono solo si `now.isBefore(expiresAt)`).
  - **Después de un `409 RESERVATION_EXPIRED`** al enviar el teléfono (CU-08), aunque la cuenta todavía muestre tiempo
    (reloj atrasado): el formulario no vuelve más, la cuenta deja de verse y quedan "Venció el tiempo para enviar el
    teléfono" y el texto de arriba. Turnos no cierra el proceso por ese `409`: lo cierra el evento de vencimiento de
    la cátedra o la reconciliación, y la app sigue consultando hasta eso o hasta el corte (3d).
- **3g. La pantalla deja de verse** (otra pantalla encima, la app en segundo plano): la consulta se pausa. Al volver,
  consulta en el momento y sigue, si no había cortado.
- **3h. Un estado que la app no conoce:** se trata como intermedio (DPA-04): "Procesando..." y sigue consultando hasta
  el corte. Motivo: no dar por terminado algo que no sabemos si terminó, y el corte ya garantiza que la consulta
  termina. Al cortar, deriva a Mis reservas como siempre.

## Postcondiciones

- **De éxito:** la app muestra el resultado del proceso, el mismo que tiene turnos (confirmado, vencido, anulado,
  fallido o cancelado).
- **De corte (3d, 3e):** la app no muestra un resultado; el usuario lo ve después en Mis reservas.
- Consultar no modifica nada en turnos (CU-08 de turnos).

## En la app (MVVM)

- **View:** `ReservationProcessScreen(processId)`. La pantalla avisa al ViewModel cuándo empieza y cuándo deja de verse
  (`onVisible()`, `onHidden()`) con `LifecycleStartEffect`, que sigue el ciclo de vida de la pantalla de Voyager: se
  pausa cuando otra pantalla la tapa, la app pasa a segundo plano o se rota. El ViewModel decide si consulta. El
  botón "Cancelar reserva" de `CONFIRMED` entra con CU-10.
- **ViewModel:** `ReservationProcessViewModel` con `ReservationProcessUiState` (proceso, tiempo restante, aviso de
  3a con su tipo, motivo del corte si cortó, y lo de CU-08 y CU-10). La consulta es una corrutina en `viewModelScope` que
  consulta, espera 2 s y repite; se cancela al pausar o al cortar. La cuenta regresiva es otra corrutina que recalcula
  el tiempo restante cada segundo con el reloj (`mm:ss`, redondeando hacia arriba, nunca negativa). Recibe un `Clock`
  por constructor.
  - **Los 2 s son entre la respuesta y la consulta siguiente**, así nunca hay dos consultas a la vez. En el emulador,
    contra turnos local, el ciclo medido fue de unos 2,5 s (issue #9).
  - **Al volver a verse**, consulta en el momento, salvo que la última respuesta sea de hace menos de 2 s: ahí espera
    lo que falta. Así, rotar (que pausa y reanuda en un instante) no agrega consultas (medido en el issue #9: al rotar,
    la consulta siguiente salió a los 2,5 s de la anterior, con el mismo ViewModel).
  - **El instante de apertura** (para el corte de 3e) se toma al crear el ViewModel. Si Android destruye la actividad,
    el ViewModel se crea de nuevo y el plazo de 3e vuelve a empezar; solo importa en `CREATING_HOLD`, que dura pocos
    segundos.
- **Model:** `ReservationApiService.process(id)`, con un plazo de 5 s (`Timeouts.PROCESS`, DPA-05: turnos responde con
  lo que tiene guardado, sin llamar a nadie). El `status` es un enum con `UNKNOWN` por defecto. `expiresAt` llega con 9
  decimales en la respuesta de `POST` y con 6 en la de `GET` (medido en el issue #9): la app lee los dos.
- **Lógica sin pantalla:** "¿sigo consultando?" es una **función pura** (`pollDecision`) del estado, `expiresAt`, el
  instante de apertura y el instante actual. Se prueba con tests parametrizados: cada estado, el corte en `expiresAt` +
  1 minuto justo antes y justo después, los 12 minutos sin `expiresAt` y el estado desconocido. Los textos de cada
  estado y de `closing.reason` también son funciones puras (`ProcessMessages.kt`), con sus tests.
- **Tests del ViewModel** con el reloj virtual de `runTest`: la consulta cada 2 s, que un error no corta, que corta en
  un estado final y en `expiresAt` + 1 minuto, el `404`, que la pausa detiene las consultas y que volver a verse
  después de rotar no agrega una consulta.
- **Medido en el emulador (issue #9):** una reserva que venció sin el teléfono, seguida en la app hasta el final: la
  cuenta llegó a 00:00 con el aviso de 3f, y unos 15 s después turnos la cerró (`EXPIRED`, `HOLD_EXPIRED`) y la
  pantalla mostró "La reserva venció sin completarse" y dejó de consultar. En segundo plano no consulta y, al volver,
  consulta en el momento. "Ir a Mis reservas" (3d) se probó con un cambio temporal del margen, que no quedó en el
  código: elige la pestaña Mis reservas, y Buscar conserva su búsqueda.

## Decisiones del proyecto

- **DPA-08 (DPT-04 de turnos):** cada 2 s, solo con la pantalla visible; corte en `CONFIRMED`, en un estado final, en
  `expiresAt` + 1 minuto o a los 12 minutos sin `expiresAt`. Un error no corta. La cuenta regresiva usa el reloj del
  teléfono: si está atrasado, la cuenta miente, pero el que decide es el servidor.
- **DPA-04:** un estado desconocido es intermedio; `phoneRequest.message` y `rejection.message` se muestran tal cual,
  con un texto propio si faltan; `closing.reason` se traduce con mensajes propios.

## Respaldo en las consignas

- Enunciado §5.12: reflejar el resultado final del proceso.
- Enunciado §7: el estado observado por REST y por Kafka puede llegar en momentos distintos; la app muestra lo que
  turnos ya hizo converger.
- Enunciado §11: una reserva confirmada por REST y Kafka y una que vence sin completar el teléfono, las dos visibles
  desde la app.
- Contrato §17: turnos le avisa a la app el pedido de teléfono y el resultado.
- Contrato §18.3: el vencimiento se muestra al usuario.
- [CU-08 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-08-consultar-estado-de-un-proceso.md)
  y el [formato del proceso](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#el-proceso-de-reserva)
  (DPT-04, DPT-05, DPT-19).
