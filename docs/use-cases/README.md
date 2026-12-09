# Casos de uso de la app Android

Casos de uso de la app KMP (Android), escritos antes de implementar. La app no tiene reglas de negocio propias: muestra
lo que responden los dos servicios del proyecto y acompaña al usuario por el proceso de reserva. Cada caso dice qué
endpoint usa, qué caso de uso del backend lo respalda y qué sección del enunciado (`PROJECT_STATEMENT-v1.md`) o del
contrato de la cátedra (`INTEGRATION_REFERENCE-v2.md`) cubre.

Las decisiones que el enunciado deja a cargo del alumno (§10, "organización de la interfaz de usuario"; §8, timeouts,
reintentos y traducción de errores) quedan registradas como **Decisión del proyecto (DPA-xx)**. El prefijo `DPA` las
distingue de las del catálogo (`DP-xx`) y de las de turnos (`DPT-xx`), que acá se citan con su prefijo.

## Fuentes

La app consume los contratos de los servicios tal cual, sin inventar campos ni endpoints:

- Turnos: [`docs/api-rest.md`](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md)
  (disponibilidad, reserva, teléfono, estado, mis reservas y cancelación) y sus casos
  [CU-01 a CU-12](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/README.md)
  (registro, login y cuenta son los de JHipster).
- Catálogo: sus casos
  [CU-05, CU-06 y CU-09](https://github.com/MLucentiniProgramacion2/catalogo-service/blob/develop/docs/use-cases/README.md)
  (búsqueda, categorías y estado de sincronización), cada uno con su sección "Contrato del endpoint".

Lo que estos casos dicen de los servicios se comprobó contra su código en `develop` (controllers, DTO y errores), no
solo contra los documentos.

## Supuestos generales

- **La app habla con los dos servicios propios, nunca con la cátedra.** Con turnos, para la cuenta, la disponibilidad
  y las reservas; con el catálogo, para buscar profesionales, listar categorías y ver el estado de sincronización
  (DP-02 del catálogo). Usa el mismo JWT de usuario con los dos. El JWT técnico de la cátedra nunca llega a la app
  (contrato §2).
- **La app no guarda datos del negocio.** No tiene base local: todo se pide en el momento. Lo único que conserva
  mientras está abierta es el JWT de la sesión (DPA-03).
- **La identidad sale del token.** Ningún pedido de la app lleva un id de usuario: el dueño de una reserva lo decide
  turnos con el JWT (DPT-21). La app tampoco decodifica el token.
- **Los backends resuelven la robustez del negocio** (idempotencia, reconciliación, convergencia con la cátedra). La
  app la completa del lado del usuario: plazos por operación, ningún reintento automático de una operación con
  efectos y mensajes que distinguen "no se hizo" de "no sabemos" (DPA-05 a DPA-07).
- **Validar el JWT no es un caso de uso:** es una precondición de todo, salvo registrarse e iniciar sesión. Un `401` en
  medio de la sesión la termina (CU-03).

## Actores

| Actor | Tipo | Participa en |
| --- | --- | --- |
| Usuario final | Principal | Todos |
| Servicio de turnos | Secundario | CU-01, CU-02, CU-03, CU-05 a CU-10 |
| Servicio de catálogo | Secundario | CU-04, CU-11 |

El reloj del teléfono no es un actor: la consulta periódica de CU-07 la dispara la pantalla del proceso abierta.

## Índice

| CU | Nombre | Objetivo | Endpoints | CU del backend |
| --- | --- | --- | --- | --- |
| [CU-01](CU-01-registrarse.md) | Registrarse | Crear la cuenta, activa al instante | `POST /api/register` (turnos) | CU-01 de turnos |
| [CU-02](CU-02-iniciar-sesion.md) | Iniciar sesión | Obtener el JWT de la sesión | `POST /api/authenticate` (turnos) | CU-02 de turnos |
| [CU-03](CU-03-ver-la-cuenta-y-cerrar-sesion.md) | Ver la cuenta y cerrar sesión | Ver quién está conectado y olvidar el JWT, a pedido o por un `401` | `GET /api/account` (turnos) | Cuenta de JHipster (CU-01 y CU-02 de turnos) |
| [CU-04](CU-04-buscar-profesionales.md) | Buscar profesionales | Filtrar por categoría, nombre, habilitado y disponibilidad | `GET /api/categories`, `GET /api/professionals` (catálogo) | CU-05 y CU-06 del catálogo |
| [CU-05](CU-05-consultar-turnos-disponibles.md) | Consultar turnos disponibles | Ver los turnos libres de un profesional, por semana | `GET /api/professionals/{id}/availability` (turnos) | CU-03 de turnos |
| [CU-06](CU-06-reservar-un-turno.md) | Reservar un turno | Revisar el turno y pedir la reserva | `POST /api/reservation-processes` (turnos) | CU-04 de turnos |
| [CU-07](CU-07-seguir-el-proceso-de-reserva.md) | Seguir el proceso de reserva | Enterarse del pedido de teléfono, de un rechazo y del resultado | `GET /api/reservation-processes/{id}` (turnos) | CU-08 de turnos (los cambios vienen de CU-05, CU-07 y CU-11) |
| [CU-08](CU-08-informar-el-telefono.md) | Informar el teléfono | Mandar el teléfono, también después de un rechazo | `POST /api/reservation-processes/{id}/phone` (turnos) | CU-06 de turnos |
| [CU-09](CU-09-consultar-mis-reservas.md) | Consultar mis reservas | Ver lo propio: en curso, confirmado y terminado | `GET /api/reservation-processes` (turnos) | CU-09 de turnos |
| [CU-10](CU-10-cancelar-una-reserva.md) | Cancelar una reserva | Cancelar una reserva confirmada propia | `POST /api/reservation-processes/{id}/cancel` (turnos) | CU-10 de turnos |
| [CU-11](CU-11-ver-el-estado-del-catalogo.md) | Ver el estado del catálogo | Ver la versión del catálogo y si la sincronización tiene un error | `GET /api/sync/status` (catálogo) | CU-09 del catálogo |

## Diagrama de casos de uso

Mermaid no tiene un diagrama de casos de uso nativo, así que se representa con un `flowchart`, como en los repos de
los servicios: los rectángulos son actores, las cápsulas son casos de uso, las líneas continuas son participación y
las punteadas son dependencias entre casos.

```mermaid
flowchart LR
    usuario["Usuario final"]

    subgraph app["App Android (KMP)"]
        CU01(["CU-01 Registrarse"])
        CU02(["CU-02 Iniciar sesión"])
        CU03(["CU-03 Ver la cuenta y cerrar sesión"])
        CU04(["CU-04 Buscar profesionales"])
        CU05(["CU-05 Consultar turnos disponibles"])
        CU06(["CU-06 Reservar un turno"])
        CU07(["CU-07 Seguir el proceso de reserva"])
        CU08(["CU-08 Informar el teléfono"])
        CU09(["CU-09 Consultar mis reservas"])
        CU10(["CU-10 Cancelar una reserva"])
        CU11(["CU-11 Ver el estado del catálogo"])
    end

    turnos["Servicio de turnos"]
    catalogo["Servicio de catálogo"]

    usuario --- CU01
    usuario --- CU02
    usuario --- CU03
    usuario --- CU04
    usuario --- CU05
    usuario --- CU06
    usuario --- CU07
    usuario --- CU08
    usuario --- CU09
    usuario --- CU10
    usuario --- CU11

    CU01 -. "después" .-> CU02
    CU04 -. "elige un profesional" .-> CU05
    CU05 -. "elige un turno" .-> CU06
    CU06 -. "abre" .-> CU07
    CU07 -. "pedido de teléfono" .-> CU08
    CU09 -. "abre un proceso" .-> CU07
    CU07 -. "una confirmada" .-> CU10
    CU07 -. "al cortar, deriva" .-> CU09

    CU01 --- turnos
    CU02 --- turnos
    CU03 --- turnos
    CU05 --- turnos
    CU06 --- turnos
    CU07 --- turnos
    CU08 --- turnos
    CU09 --- turnos
    CU10 --- turnos
    CU04 --- catalogo
    CU11 --- catalogo
```

## Pantallas y navegación (DPA-15)

La navegación es la de Voyager, como en el repositorio de referencia de la materia
([`dqmdz/kmp.cliente.producto`](https://github.com/dqmdz/kmp.cliente.producto)): un `Navigator` raíz con pantallas que
se apilan y, después del login, una `MainScreen` con un `TabNavigator` y la barra inferior. Las pantallas de detalle se
apilan en el `Navigator` raíz, encima de `MainScreen`: tapan la barra y "atrás" vuelve a la pestaña donde estaba.

```mermaid
flowchart TD
    login["LoginScreen (CU-02)"] -->|"Crear cuenta"| registro["RegisterScreen (CU-01)"]
    registro -->|"201: vuelve con el login cargado"| login
    login -->|"200: reemplaza toda la pila"| main["MainScreen: TabNavigator"]

    main --> tabBuscar["Pestaña Buscar (CU-04)"]
    main --> tabReservas["Pestaña Mis reservas (CU-09)"]
    main --> tabCuenta["Pestaña Cuenta (CU-03 y CU-11)"]

    tabBuscar -->|"un profesional habilitado"| disp["AvailabilityScreen (CU-05)"]
    disp -->|"un turno"| resumen["ConfirmReservationScreen (CU-06)"]
    resumen -->|"202 o 200: reemplaza al resumen"| proceso["ReservationProcessScreen (CU-07, CU-08, CU-10)"]
    tabReservas -->|"un proceso"| proceso
    proceso -->|"corte del seguimiento: Ir a Mis reservas"| tabReservas

    main -. "401 en cualquier pedido autenticado, o Cerrar sesión" .-> login
```

- **Pila al reservar:** el resumen se **reemplaza** por la pantalla del proceso, así que "atrás" desde el proceso vuelve
  a la disponibilidad y no a un resumen ya usado.
- **Ir a Mis reservas** (desde CU-06, CU-07 o CU-10) vacía la pila hasta `MainScreen` y elige esa pestaña, que se
  recarga desde la primera página aunque haya un error a la vista: es un pedido del usuario, no un reintento
  automático (CU-09, paso 7).
- **Login y cierre de sesión** reemplazan toda la pila: "atrás" nunca vuelve a una sesión anterior ni al login. Lo
  hace solo `App`, que observa `SessionStore` y reemplaza la pila si empieza con la pantalla equivocada; también
  después de que Voyager la restaura (si Android mató el proceso con la sesión abierta, vuelve al login).
- **Cada `Screen` usa `uniqueScreenKey`** (los `Tab`, no). Voyager guarda el ViewModel de cada pantalla por su `key`, y
  la `key` por defecto es el nombre de la clase: dos pantallas del mismo tipo compartirían el ViewModel (medido en el
  issue #5).
- **Los ViewModels de las pestañas los crea `MainScreen`**, fuera del `TabNavigator`, y les llegan a las pestañas por
  un `CompositionLocal` (`MainTabViewModels`). Así viven en el `ViewModelStore` de `MainScreen`, que dura mientras
  `MainScreen` está en la pila. Motivo: Voyager compone solo la pantalla de arriba, así que al apilar una de detalle el
  `TabNavigator` sale de la composición y libera las pestañas; si cada pestaña creara su ViewModel, Buscar perdería
  los filtros y la lista al volver de la disponibilidad (medido en el issue #9). Al cerrar sesión o vencer, `App`
  saca `MainScreen` de la pila y los ViewModels se limpian con ella (medido en el issue #9). Crearlos no pide nada:
  cada pestaña pide al aparecer.

## Cómo se reparte MVVM

| Capa | Qué es acá | Regla |
| --- | --- | --- |
| **View** | Las `Screen` y `Tab` de Voyager y sus composables | Solo dibujan el `UiState` y llaman funciones del ViewModel. No llaman a un `ApiService`, no lanzan corrutinas de red y no deciden reglas. En el repo de referencia la pestaña carga los productos con `remember` y `rememberCoroutineScope`; acá eso va al ViewModel |
| **ViewModel** | Una clase por pantalla, que extiende `ViewModel` | Expone **un** `StateFlow<XxxUiState>` (un `data class` inmutable) y una función por evento. Corre los pedidos en `viewModelScope`, traduce el `ApiError` a lo que ve el usuario y no conoce al `Navigator`: la navegación sale como un evento de una sola vez que la pantalla consume. No importa nada de `androidx.compose.ui` |
| **Model** | Los `XxxApiService` (interfaz + implementación con Ktor) y sus DTO `@Serializable` | Hacen el pedido con el `HttpClient` compartido y devuelven `ApiResult<T>`: `Success(value)` o `Failure(ApiError)`. Nunca le tiran una excepción al ViewModel, salvo `CancellationException`, que se relanza |

| Pantalla | ViewModel | ApiService | CU |
| --- | --- | --- | --- |
| `RegisterScreen` | `RegisterViewModel` | `AuthApiService` | CU-01 |
| `LoginScreen` | `LoginViewModel` | `AuthApiService` | CU-02 |
| `AccountTab` | `AccountViewModel` | `AuthApiService` (cuenta), `CatalogApiService` (estado) | CU-03, CU-11 |
| `SearchTab` | `SearchViewModel` | `CatalogApiService` | CU-04 |
| `AvailabilityScreen` | `AvailabilityViewModel` | `ReservationApiService` | CU-05 |
| `ConfirmReservationScreen` | `ConfirmReservationViewModel` | `ReservationApiService` | CU-06 |
| `ReservationProcessScreen` | `ReservationProcessViewModel` | `ReservationApiService` | CU-07, CU-08, CU-10 |
| `MyReservationsTab` | `MyReservationsViewModel` | `ReservationApiService` | CU-09 |

Fuera de las pantallas:

- **`SessionStore`:** el JWT en memoria, como `StateFlow<Session?>` (DPA-03). `App` lo observa y, cuando pasa a `null`,
  reemplaza la pila por el login. Ningún ViewModel navega al login por su cuenta.
- **`HttpClient` compartido:** agrega `Authorization: Bearer` en **un solo lugar** a los pedidos autenticados, y nunca a
  `POST /api/register` ni a `POST /api/authenticate`. Lo arma `AppContainer`, que también crea los `ApiService`
  (inyección a mano).
- **Lógica sin pantalla:** las decisiones con reglas son funciones puras o métodos del ViewModel, con su test: si se
  sigue consultando el proceso (CU-07), el rango de la semana (CU-05), qué grupo de estados pide cada filtro (CU-09) y
  la traducción de un `ApiError` a un mensaje.

## Comportamiento transversal

### Errores (DPA-04)

Todo pedido termina en un `ApiResult`. Un `Failure` lleva un `ApiError` de uno de estos tipos, que siempre dice **cuál**
de los dos servicios falló (enunciado §8, indisponibilidad de uno de los servicios propios):

| `ApiError` | Cómo se reconoce | Qué ve el usuario (por defecto) |
| --- | --- | --- |
| No se pudo conectar | Conexión rechazada, sin red o vencido el plazo de conexión. **El pedido no llegó** | "No se pudo conectar con el servicio de turnos" (o "de catálogo"). En una operación con efectos, además, "no se hizo" |
| No respondió a tiempo | Venció el plazo del pedido después de conectar. **Puede haber llegado** | En una consulta, "El servicio de turnos no respondió". En una operación con efectos, el "no sabemos" de cada caso (DPA-07) |
| Respuesta HTTP de error | Un `4xx` o `5xx`, con su status, su `code` (si vino) y las propiedades que documenta el caso | El mensaje de la tabla del caso |
| Respuesta ilegible | Un `2xx` cuyo cuerpo no se puede leer | "El servicio de turnos respondió algo inesperado" |

Reglas de lectura y traducción:

- **Se decide por el status HTTP de la respuesta y por `code`**, nunca por `detail` ni por el `message` de
  `fieldErrors`, que salen en el idioma de la JVM (contrato §13). El status se toma de la línea de respuesta: el
  `status` del cuerpo de `problem+json` es el mismo número, y la app no lo lee (un `401` o un `403` ni siquiera trae
  cuerpo).
- **Los `409` que informan el estado del proceso** (`RESERVATION_PROCESS_CLOSED` y `RESERVATION_NOT_CANCELLABLE`) lo
  traen en `processStatus`. La app no lo necesita: relee el proceso, porque para redibujar la pantalla hace falta el
  proceso entero (DPA-12).
- **El cuerpo de un error se lee como `JsonObject`**, campo por campo y tolerando lo que falte: los `401` y `403` del
  filtro de seguridad vienen **sin cuerpo**, el `401` de `POST /api/authenticate` trae `problem+json` sin `code`, y el
  `401 USER_NOT_FOUND` de reservar trae `code`.
- **Del cuerpo de un error la app usa solo `code`** y lo que documenta cada caso: el final de `type` en el registro
  (CU-01, el único error sin `code` que importa), el `field` de cada `fieldError` para marcar el campo (nunca su
  `message`) y propiedades extra como `processId` en `RESERVATION_IN_PROGRESS` (CU-06), que puede faltar. Del lado de
  los headers, `Retry-After` (segundos) de los `503` del catálogo.
- **Un `code` que la app no conoce**, o un error sin `code` que no está en la tabla del caso: mensaje genérico propio
  según el status, que dice qué servicio falló ("No se pudo completar la operación en el servicio de turnos" para un
  `4xx`, "El servicio de turnos tuvo un error. Probá de nuevo" para un `5xx`). El `detail` nunca se muestra en
  pantalla; puede ir al log de la app para diagnosticar, porque los dos servicios garantizan que no repite lo que mandó
  el cliente.
- **Los DTO ignoran las claves que no conocen** (`ignoreUnknownKeys = true` en el `Json`, como el repo de referencia):
  un campo nuevo del backend, o uno que el DTO no declara porque la app no lo usa, no rompe la lectura.
- **Los enums del contrato tienen un valor `UNKNOWN` por defecto** (`coerceInputValues = true` en el `Json`): un valor
  nuevo del backend no rompe la app. Son el estado del proceso y el estado de cada día de la disponibilidad. Un estado
  del proceso desconocido se trata como **intermedio** (CU-07); un estado del día desconocido muestra el texto neutro
  (CU-05).

Mensajes comunes a varios casos:

| Respuesta | Qué ve el usuario |
| --- | --- |
| `401` en un endpoint autenticado | CU-03: vuelve al login con "Tu sesión venció. Iniciá sesión de nuevo" |
| `403` | "No tenés permiso para esta operación" (no debería pasar con un usuario común) |
| `503 CATALOG_NOT_INITIALIZED` (catálogo) | "El catálogo todavía no está disponible", y con `Retry-After`, "Probá en N segundos" |
| `503 CATALOG_UNAVAILABLE` (turnos) | "No se pudo consultar el catálogo de profesionales. Probá en un rato", y con `Retry-After`, el tiempo |
| `503 CATEDRA_UNAVAILABLE` (turnos) | "El sistema de turnos de la cátedra no responde. Probá en un rato" |
| `502 UPSTREAM_INVALID_RESPONSE` (turnos) | "Un servicio respondió de una forma inesperada. Probá de nuevo" |
| `500 INTERNAL_ERROR` (turnos) | "El servicio de turnos tuvo un error. Probá de nuevo" |

### Plazos (DPA-05)

Cada pedido tiene un plazo **mayor que el peor caso del backend** para esa operación: si la app cortara antes, diría
"falló" mientras el servidor todavía lo está haciendo. Los peores casos salen de la configuración de turnos (DPT-08,
DPT-13: 2 s de conexión y 5 s de respuesta por llamada a la cátedra o al catálogo) y de su ADR 0006 (envío del
teléfono):

| Operación | Peor caso en el backend | Plazo de la app |
| --- | --- | --- |
| Conectar (cualquier pedido) | — | 5 s |
| Registro, login y cuenta | Local de turnos | 10 s |
| Búsqueda, categorías y estado del catálogo | Local del catálogo | 10 s |
| Disponibilidad | Catálogo (2 + 5) + ocupaciones de la cátedra (2 + 5) ≈ 14 s | 20 s |
| Reservar | Catálogo + crear el hold + confirmarlo ≈ 21 s | 30 s |
| Informar el teléfono | Comprobar el topic (5 s) + esperar el envío (8 s) = 13 s | 20 s |
| Estado de un proceso | Local de turnos | 5 s |
| Mis reservas | Listado de la cátedra, plazo total de 10 s | 20 s |
| Cancelar | Cancelación en la cátedra (2 + 5) ≈ 7 s | 15 s |

En el emulador, una conexión rechazada falla al instante: los 5 s de conexión solo pesan cuando el host no responde.

### Reintentos (DPA-06 y DPA-07)

- **La app no reintenta sola.** Cada error ofrece "Reintentar" y el usuario decide. La única repetición automática es
  la consulta del proceso cada 2 s (CU-07), que tiene corte.
- **Las operaciones con efectos nunca se repiten solas** (reservar, mandar el teléfono, cancelar), como pide el
  contrato §18.4.
- **Repetirlas a pedido del usuario es seguro**, porque los backends lo garantizan: reservar el mismo turno devuelve el
  proceso existente (DPT-17), un teléfono ya enviado responde `409 PHONE_ALREADY_SUBMITTED` y cancelar algo cancelado
  devuelve su estado. Por eso, ante un "no sabemos", la app ofrece reintentar.

### Fechas y horas (DPA-09)

- **"Hoy"** es el de la zona de atención, `America/Argentina/Mendoza` (DPT-10), no el de la zona del teléfono. Se
  calcula con `kotlinx-datetime` y un `Clock` que cada ViewModel recibe por constructor; la zona es una sola constante
  (`ATTENTION_ZONE`). Los tests corren con la JVM en UTC, así un uso de la zona del sistema por error falla en
  cualquier máquina.
- **Horas en las respuestas:** la app acepta `HH:mm` y `HH:mm:ss` (contrato §4), aunque hoy los dos servicios respondan
  siempre `HH:mm:ss`. Las muestra como `HH:mm`.
- **Horas en los pedidos:** a turnos, la hora del turno va como `HH:mm`; al catálogo, la franja de la búsqueda también.
- **Instantes** (`expiresAt`, `confirmedAt`, `cancelledAt`): ISO-8601 en UTC; se muestran en la zona de atención.

### Datos sensibles (DPA-10)

- El JWT, la contraseña, el teléfono y el motivo de cancelación **nunca** van a un log, a un `toString()` ni a un
  mensaje de error. El plugin `Logging` de Ktor no se instala.
- La contraseña y el teléfono **salen del estado** del ViewModel al mandar el pedido (no al terminar), sin
  excepciones, salga bien o mal. El motivo de cancelación, también.
- La app no manda ningún id de usuario ni recibe credenciales de la cátedra.

### Red (DPA-11)

- Dos URL base, una por servicio. En el emulador, `http://10.0.2.2:8080` (turnos) y `http://10.0.2.2:8081` (catálogo).
- Un teléfono físico llega por USB con `adb reverse tcp:8080 tcp:8080` y `adb reverse tcp:8081 tcp:8081`, y la app usa
  `http://localhost:8080` y `:8081`, elegidas por una opción de build. Los Compose de los servicios siguen publicando
  solo en `127.0.0.1` y ninguna IP de la red local se escribe en el repo.
- **HTTP sin TLS solo hacia `10.0.2.2` y `localhost`.** Lo garantiza un control en `ApiConfig`: una URL base `http`
  solo puede ir a uno de esos dos hosts (con `https` no restringe); con otra, `ApiConfig` no se crea. Hace falta porque
  **el motor CIO de Ktor no respeta `network_security_config.xml`**: abre sus propios sockets, y en el issue #5 llegó
  por HTTP a `10.0.2.2` con una configuración que solo permitía `localhost`. El archivo queda igual, con los dos hosts
  y nunca `usesCleartextTraffic="true"` global, porque declara la intención y lo respeta cualquier otro cliente. Sin
  HTTPS es una **limitación del sistema** (ver DPA-11 abajo y [`SEGURIDAD.md`](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/SEGURIDAD.md)).

## Decisiones del proyecto

| DPA | Decisión | Casos |
| --- | --- | --- |
| DPA-01 | **MVVM** sobre la base del [repositorio de referencia de la materia](https://github.com/dqmdz/kmp.cliente.producto) (mismas librerías y versiones): Compose Multiplatform, Voyager, Ktor con el motor CIO y kotlinx.serialization. View = `Screen`/`Tab` de Voyager; ViewModel = `ViewModel` de `org.jetbrains.androidx.lifecycle`, uno por pantalla, con un `StateFlow`; Model = `XxxApiService` + DTO. Dependencias armadas a mano en un `AppContainer`, sin Koin. | Todos |
| DPA-02 | **Solo Android** como plataforma entregada (enunciado §3.2). Todo el código en `commonMain`, salvo `MainActivity` y la configuración de red de Android. | Todos |
| DPA-03 | **El JWT vive solo en memoria** (`SessionStore`) mientras la app está abierta. `rememberMe` va en `false` a propósito: un token de 30 días no tiene sentido si no se guarda (sin él, turnos lo emite por 24 h). Un `401` en un endpoint autenticado de cualquiera de los dos servicios cierra la sesión. **Limitación documentada:** al cerrar la app hay que volver a iniciar sesión; guardarlo cifrado en Android quedó descartado por alcance. | CU-02, CU-03 |
| DPA-04 | **Errores por status HTTP y `code`** (en el registro, por el final de `type`). Del cuerpo solo se usan `code` y las propiedades que documenta cada caso. Mensajes propios en español; un `code` desconocido da un mensaje genérico por status que dice qué servicio falló; el `detail` nunca se muestra (puede ir al log). Enums con `UNKNOWN`; un estado del proceso desconocido se trata como intermedio. `phoneRequest.message` y `rejection.message` de la cátedra se muestran tal cual, con un texto propio si faltan. | Todos |
| DPA-05 | **Plazos por operación**, mayores que el peor caso del backend (tabla de "Plazos"). Se aplican con `HttpTimeout` de Ktor. | Todos |
| DPA-06 | **Sin reintentos automáticos**, salvo la consulta periódica del proceso. Cada error ofrece "Reintentar". Cumple "reintentos limitados" (enunciado §8): la consulta automática tiene corte, el resto lo decide el usuario, las operaciones con efectos nunca se repiten solas (contrato §18.4) y turnos reintenta en segundo plano lo que corresponde (CU-11 de turnos). | Todos |
| DPA-07 | **Sin respuesta en una operación con efectos es "no sabemos", no "falló"**, igual que `HOLD_OUTCOME_UNKNOWN`, `PHONE_SUBMISSION_UNCONFIRMED` y `CANCELLATION_OUTCOME_UNKNOWN`. "No se pudo conectar" sí es "no se hizo". La app muestra el "no sabemos" y ofrece reintentar, que es la consulta segura; no consulta sola antes (motivos en CU-06). | CU-06, CU-08, CU-10 |
| DPA-08 | **Seguimiento del proceso (DPT-04 de turnos):** consulta cada 2 s solo con la pantalla visible; corta en `CONFIRMED` o en un estado final, o al pasar `expiresAt` + 1 minuto, y deriva a "Mis reservas". Sin `expiresAt`, corta a los 12 minutos de abrir la pantalla. Un error en una consulta no corta. La cuenta regresiva usa el reloj del teléfono. | CU-07, CU-08 |
| DPA-09 | **Fechas:** "hoy" en `America/Argentina/Mendoza`. Disponibilidad por semanas de 7 días desde hoy, sin pasar de hoy + 60, y sin reutilizar una semana ya vista. Horas aceptadas `HH:mm` y `HH:mm:ss`; se muestran y se mandan `HH:mm`. | CU-04, CU-05, CU-06 |
| DPA-10 | **Datos sensibles:** el JWT, la contraseña, el teléfono y el motivo de cancelación no van a ningún log ni `toString()`. La contraseña, el teléfono y el motivo salen del estado al mandar el pedido, sin excepciones. | CU-01, CU-02, CU-08, CU-10 |
| DPA-11 | **Red:** URL base configurables; emulador por `10.0.2.2`, teléfono físico por `adb reverse` y `localhost` (opción de build). HTTP sin TLS solo hacia `10.0.2.2` y `localhost`, garantizado por un control en `ApiConfig` (una URL `http` solo puede ir a esos hosts; con `https` no restringe), porque el motor CIO no respeta `network_security_config.xml` (medido en el issue #5); el archivo queda porque declara la intención y lo respeta cualquier otro cliente. **Limitación del sistema:** sin HTTPS, el enunciado §9 ("proteger la comunicación entre la interfaz y los servicios backend") queda a medias; se documenta en [`SEGURIDAD.md`](https://github.com/MLucentiniProgramacion2/DOCUMENTACION/blob/main/SEGURIDAD.md). Atenuantes: el tráfico no sale de la computadora (emulador) ni del cable (USB), el JWT vive en memoria y dura 24 h, y la app solo acepta HTTP hacia esos dos hosts. **Pasar a TLS** (leído en la documentación y el código de Ktor, no medido): el servidor tiene que ofrecer TLS 1.2, porque el cliente TLS de CIO no tiene TLS 1.3; y la app tiene que confiar en el certificado: con una CA pública, CIO usa sin configuración el gestor de confianza del sistema; con una CA propia, hay que dársela al motor en el código (`engine { https { trustManager = ... } }`). Que CIO tome los `trust-anchors` de `network_security_config.xml` no está verificado: con la regla de cleartext no lo hizo. | Todos |
| DPA-12 | **Un `409` que trae el estado del proceso** (`RESERVATION_PROCESS_CLOSED`, `RESERVATION_NOT_CANCELLABLE`): la app **relee el proceso** (`GET /api/reservation-processes/{id}`) y lo muestra. Turnos manda el estado en `processStatus` (antes era un segundo `status` que chocaba con el de `problem+json`; lo cambió el issue #19 de turnos), pero la app no lo usa: para redibujar la pantalla necesita el proceso entero (`expiresAt`, `confirmation`, `closing`...), no solo el nombre del estado. | CU-08, CU-10 |
| DPA-13 | **Un texto por estado del día** (DPT-25 de turnos): `NO_SCHEDULE` dice "No atiende este día", `DAY_OVER` "Ya no quedan turnos hoy", `FULLY_BOOKED` "Sin turnos libres" y `AVAILABLE` muestra un botón por turno. Un estado que la app no conoce (`UNKNOWN`) dice "Sin turnos disponibles", el texto neutro. Si ningún día de la semana es `AVAILABLE`, arriba se suma "No hay turnos libres esta semana". | CU-05 |
| DPA-14 | **Listas paginadas con "Cargar más"**, de a 20, en el orden del backend. La búsqueda se reinicia si cambia `catalogVersion` entre páginas; Mis reservas descarta un `id` repetido. | CU-04, CU-09 |
| DPA-15 | **Navegación:** Voyager con un `Navigator` raíz; después del login, `MainScreen` con las pestañas Buscar, Mis reservas y Cuenta; las pantallas de detalle se apilan en el `Navigator` raíz. Los ViewModels de las pestañas los crea `MainScreen`, para que sobrevivan a que se apile una pantalla encima. CU-11 entra como sección de la pestaña Cuenta. | Todos |
| DPA-16 | **Quién está conectado:** la pestaña Cuenta pide `GET /api/account` a turnos al abrirse y muestra login, nombre y apellido tal como los tiene turnos. No se guarda en `SessionStore` ni se pide en el login. | CU-03 |

## Pendientes en otros repos

Lo que la app necesita o encuentra en un servicio va en un issue de ese repo (desde acá no se toca).

**Hoy no hay pendientes.** Los tres que dejó el issue #1 de la app los resolvió el
[issue #19 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/issues/19): el estado de cada día en la
disponibilidad (DPA-13), el `status` repetido de los `409` con el estado del proceso (DPA-12) y
`closing.message` sin documentar (CU-07).

## Cobertura del enunciado y del contrato

| Fuente | Qué pide | Dónde |
| --- | --- | --- |
| Enunciado §3.2 | Registro desde KMP con `login`, `password`, `firstName`, `lastName`, `email`, `imageUrl` (opcional) y `langKey`; login; JWT durante la sesión | CU-01, CU-02, CU-03 |
| Enunciado §4.1 y §5.7 | Búsqueda con filtros por categoría, nombre, habilitado y disponibilidad, usable desde la app; informar el estado y los errores de sincronización (§4.1) | CU-04; CU-11 |
| Enunciado §5.8 y §7 | Presentar los turnos disponibles | CU-05 |
| Enunciado §5.9, §5.10 y §7 | Hold y confirmación inicial (en turnos, en un solo pedido, DPT-03) | CU-06 |
| Enunciado §5.11 | Responder el pedido de información adicional | CU-08 |
| Enunciado §5.12 y §7 | Reflejar el resultado final y permitir consultarlo | CU-07, CU-09 |
| Enunciado §5.13 | Consultar las propias reservas | CU-09 |
| Enunciado §5.14 | Cancelar una reserva propia confirmada | CU-10 |
| Enunciado §5.15 | Informar errores de integración | "Errores" y la tabla de cada caso; CU-11 para el catálogo |
| Enunciado §8 | Caída de un servicio propio o de la cátedra, timeout o respuesta perdida, vencimiento, datos inválidos; timeouts y reintentos limitados | DPA-04 a DPA-08 |
| Enunciado §9 | JWT exigido, no exponer secretos ni datos en logs, no mandar ids de usuario, proteger la comunicación | DPA-03, DPA-10, DPA-11 (TLS a medias) |
| Enunciado §10 | Organización de la interfaz | DPA-01, DPA-15 |
| Enunciado §11 | Reserva confirmada, reserva que vence, consulta y cancelación sin acceso cruzado, filtros, evidencias de sincronización | CU-04, CU-07 a CU-11, mostradas desde la app; CU-03 muestra qué usuario está conectado |
| Contrato §2 | El JWT técnico nunca llega a la app | "Supuestos generales" |
| Contrato §4 | Fechas `yyyy-MM-dd`, instantes UTC, horas `HH:mm` y `HH:mm:ss` | DPA-09 |
| Contrato §13 | Decidir por `status` y `code`; `401` y `403` sin `code` | DPA-04 |
| Contrato §15.5 | Formato del teléfono | CU-08 |
| Contrato §17 | La app selecciona, confirma, informa el teléfono y ve el resultado | CU-05 a CU-08 |
| Contrato §18.3 | Mostrar el vencimiento | CU-07, CU-08 |
| Contrato §18.4 | Un timeout no prueba que algo falló; reintentos limitados | DPA-06, DPA-07 |
