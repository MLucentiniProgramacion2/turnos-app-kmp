# CU-09: Consultar mis reservas

## Objetivo

Que el usuario vea sus reservas y procesos (en curso, confirmados y terminados), solo los propios, con el estado de la
cátedra cuando está disponible.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-09 de turnos), que cruza los procesos locales con la cátedra.

## Disparadores

- El usuario abre la pestaña "Mis reservas".
- La app lo deriva desde CU-06, CU-07, CU-08 o CU-10 ("Ir a Mis reservas", "Ver mis reservas").

## Precondiciones

- Hay sesión (CU-02).

## Flujo principal

1. La app muestra un selector arriba, con "Todas" por defecto. Cada opción es un grupo de estados:

| Opción | `status` que manda |
| --- | --- |
| Todas | ninguno |
| En curso | `CREATING_HOLD,HOLD_CREATED,WAITING_FOR_PHONE_REQUEST,PHONE_REQUESTED,PHONE_SUBMITTED,PHONE_REJECTED` |
| Confirmadas | `CONFIRMED` |
| Terminadas | `CANCELLED,EXPIRED,INVALID,FAILED` |

2. La app manda `GET /api/reservation-processes?status=...&page=0&size=20` a turnos.
3. Turnos responde `200` con la página: los procesos del usuario del token, ya convergidos con la cátedra, ordenados por
   fecha y hora del turno, de la más nueva a la más vieja.
4. La app muestra cada proceso: profesional y categoría (los datos guardados al reservar), fecha y hora del turno, y el
   estado en palabras ("Confirmada", "Esperando tu teléfono", "Vencida", "Cancelada"...). Un proceso en curso lleva una
   marca para que se note que falta algo.
5. Si quedan páginas (`page + 1 < totalPages`), "Cargar más" pide la siguiente con el mismo filtro y la **agrega**
   (DPA-14).
6. El usuario toca un proceso y la app abre su pantalla (CU-07): si está en curso, lo sigue; si está confirmado, desde
   ahí se cancela (CU-10).
7. Cada vez que la pestaña vuelve a verse (al elegirla, al volver de CU-07 o de CU-10, al volver del segundo plano o al
   rotar), la app recarga desde la página 0 con el filtro elegido. Las páginas que se habían agregado con "Cargar más"
   se pierden: la lista vuelve a la primera. Mientras recarga, la lista anterior sigue a la vista. Dos excepciones:
   - **con un error a la vista no recarga sola**: sería un reintento automático (DPA-06); el usuario decide con
     "Reintentar";
   - **con una carga en curso no pide otra**: la deja terminar.

   "Ir a Mis reservas" y "Ver mis reservas" (desde CU-06, CU-07, CU-08 o CU-10) son un **pedido explícito**: recargan
   desde la página 0 aunque haya un error a la vista, y cancelan un "Cargar más" en curso. Si ya hay una página 0 en
   curso (la que lanzó la pestaña al volver a verse), no piden otra: en cualquier orden sale un solo pedido.

## Flujos alternativos

- **3a. `catedraUpToDate: false`:** la lista viene con los datos locales y la app muestra un aviso arriba: "No se pudo
  actualizar con la cátedra. Puede que algún estado esté atrasado". No es un error: la lista se muestra igual (DPT-23).
  El aviso sigue mientras alguna página a la vista haya venido así: lo fija la página 0, cada "Cargar más" lo puede
  prender y ninguno lo apaga. Se va con la próxima recarga desde la página 0 que venga al día.
- **3b. La lista está vacía:** "Todavía no tenés reservas" o, con un filtro, "No tenés reservas en este grupo".
- **3c. Un proceso pedido como "Confirmadas" viene `CANCELLED`:** es su estado actual, porque turnos filtra antes de
  converger con la cátedra. La app lo muestra con su estado real.
- **3d. Un proceso con un estado que la app no conoce:** "Estado desconocido", sin romper la lista (DPA-04). Tocarlo
  abre CU-07, que lo trata como intermedio.
- **5a. Entre dos páginas entró un proceso nuevo** (por ejemplo, una reserva hecha mientras la lista estaba cargada): va
  arriba por el orden y corre las páginas, así que la página siguiente puede repetir el último de la anterior. La app
  **descarta un `id` repetido** (DPA-14).
- **2a. Errores:**

| Respuesta | Qué ve el usuario |
| --- | --- |
| `400 VALIDATION_ERROR` | "No se pudo cargar la lista" (no debería pasar: los grupos de estados son fijos) |
| `401` | CU-03 (sesión vencida) |
| Sin conexión o sin respuesta (20 s) | "No se pudo conectar con el servicio de turnos" o "El servicio de turnos no respondió", con "Reintentar" |
| Otro error | El mensaje común del [README](README.md#errores-dpa-04) y "Reintentar" |

  Con la cátedra caída la lista funciona igual (3a): solo turnos caído la impide (enunciado §8).

  Si falla la página 0, la lista se vacía y queda el error con "Reintentar", que repite la página 0. Si falla un
  "Cargar más", la lista ya cargada sigue a la vista y "Reintentar" repite esa página. El `401` no tiene mensaje propio,
  pero cuenta como falla: no se muestra "Todavía no tenés reservas".

## Postcondiciones

- La app muestra los procesos propios. Consultar puede hacer avanzar un proceso en turnos (convergencia con la cátedra,
  CU-09 de turnos), pero nunca lo hace retroceder; para la app es una consulta.

## En la app (MVVM)

- **View:** `MyReservationsTab` (Voyager `Tab`), con el selector y la lista con "Cargar más". Avisa al ViewModel cuando
  la pestaña vuelve a verse con `LifecycleStartEffect`, que corre al entrar en la composición y también al volver del
  segundo plano (`LaunchedEffect(Unit)` no ve esto último). Abre CU-07 en el `Navigator` raíz cuando el estado trae el
  evento.
- **ViewModel:** `MyReservationsViewModel`, creado por `MainScreen` (DPA-15), con `MyReservationsUiState` (filtro,
  procesos, `page`, `totalPages`, `catedraUpToDate`, qué página carga, error y página que falló), `onVisible()`,
  `onReloadRequested()` (el pedido explícito del paso 7, que llama `MainScreen` al atender "Ir a Mis reservas"),
  `onFilterSelected(filtro)`, `onLoadMore()`, `onRetry()` y `onProcessSelected(id)`, que emite el evento de navegación
  a CU-07. Una sola carga a la vez: cambiar el filtro o el pedido explícito cancelan la anterior, y su respuesta nunca
  llega a la lista.
- **Model:** `ReservationApiService.myReservations(statuses, page, size)`, con un parámetro `status` por estado
  (`?status=CANCELLED&status=EXPIRED...`; turnos acepta también la coma, pero repetirlo no depende de cómo se parte el
  valor) y un plazo de 20 s (DPA-05).
- **Lógica sin pantalla** (`MyReservationsMessages.kt`): qué estados pide cada grupo, el texto de cada estado, la marca
  de en curso, la unión de páginas sin repetidos y los mensajes de error, con test.
- **Tests del ViewModel:** "Cargar más" que agrega, el descarte de un `id` repetido cuando una página corre (5a), el
  aviso de `catedraUpToDate: false`, un estado desconocido en la lista, cada fila de la tabla de errores, un cambio de
  filtro con una carga en curso, la recarga desde la página 0, que con un error a la vista no recarga sola y que la
  recarga al volver y el pedido explícito, en cualquier orden, mandan un solo pedido.

## Decisiones del proyecto

- **Recarga al volver (paso 7):** la lista se pide de nuevo cada vez que se ve, porque los procesos cambian solos
  (convergencia, vencimiento) y la app no guarda nada (DPA-03). Limitación: si el usuario apila un proceso mientras la
  página 0 todavía carga y vuelve con "Ir a Mis reservas" antes de que termine, el pedido explícito deja terminar esa
  carga, que salió antes y podría no traer una reserva recién creada. Hace falta que la carga dure más que todo ese
  recorrido; la próxima vez que la pestaña se vea, aparece.

- **DPA-14:** "Cargar más" de a 20, con descarte de `id` repetidos.
- **Filtros por grupo:** el usuario piensa en "en curso", "confirmadas" y "terminadas", no en los 11 estados de turnos.
- **Sin acceso cruzado:** la app no tiene ningún camino para pedir procesos de otro usuario. Turnos los filtra por el
  token (DPT-01, DPT-21) y un `id` ajeno responde `404` (DPT-19). La evidencia se muestra con dos usuarios en dos
  sesiones, con la pestaña Cuenta (CU-03) mostrando cuál está conectado.

## Respaldo en las consignas

- Enunciado §5.13: cada usuario consulta sus propias reservas.
- Enunciado §7: REST y Kafka pueden llegar en distinto orden; la app muestra lo que turnos ya hizo converger.
- Enunciado §8: la cátedra caída no impide ver lo propio.
- Enunciado §9 y §11: consulta de reservas propias sin acceso cruzado entre usuarios comunes.
- [CU-09 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-09-consultar-mis-reservas.md)
  y su [contrato REST](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md#cu-09-mis-reservas)
  (DPT-01, DPT-21, DPT-23).
