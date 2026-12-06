# CU-03: Ver la cuenta y cerrar sesión

## Objetivo

Que el usuario vea con qué cuenta está conectado y pueda cerrar la sesión. La sesión también termina sola cuando un
servicio responde que el token ya no sirve.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (`GET /api/account` de JHipster).

## Disparadores

- El usuario abre la pestaña "Cuenta" (ver la cuenta).
- El usuario toca "Cerrar sesión" en esa pestaña.
- **Cualquier pedido autenticado** a turnos o al catálogo responde `401` (sesión vencida).

## Precondiciones

- Hay una sesión abierta (CU-02).

## Flujo principal: ver la cuenta

1. Al abrirse la pestaña, la app manda `GET /api/account` a turnos. Una vez por aparición (al elegirla, al volver a
   ella o al recrearse la actividad), no en cada redibujo; si ya hay un pedido en curso, no manda otro.
2. Turnos responde `200` con la cuenta del usuario del token.
3. La app muestra el login, el nombre y el apellido tal como los tiene turnos (el login, en minúsculas). Nombre y
   apellido pueden venir `null`, porque el DTO de JHipster no los garantiza (por ejemplo, un usuario cargado en la
   base antes de DPT-02): se muestra lo que venga, y si no viene ninguno, solo el login. El resto de los campos
   (`id`, `email`, autoridades, auditoría) se ignora y no se guarda.

Es lo que deja ver en una evidencia qué usuario está conectado (por ejemplo, que un usuario común no ve las reservas
de otro). La cuenta se pide cada vez que se abre la pestaña; no se guarda en `SessionStore`.

## Flujo principal: cerrar sesión

1. El usuario toca "Cerrar sesión".
2. La app borra el token de `SessionStore`.
3. La app reemplaza toda la pila por el login. "Atrás" no vuelve a la sesión anterior.

No hay pedido al servidor: el JWT no tiene estado en turnos, así que cerrar sesión es olvidarlo (CU-02 de turnos). El
token sigue siendo válido hasta que vence para quien lo tenga; como solo estaba en memoria, al borrarlo deja de existir
en el teléfono.

## Flujos alternativos

- **Ver la cuenta, 2a. `GET /api/account` falla:**

| Respuesta | Qué ve el usuario |
| --- | --- |
| `401` | Sesión vencida (ver abajo) |
| `400` | El usuario del token ya no existe (turnos lanza `AccountResourceException`, anotada `400`): mensaje genérico y "Reintentar" |
| Otro error, sin conexión o sin respuesta | El mensaje de la tabla de errores del [README](README.md#errores-dpa-04) y "Reintentar" |

  En todos los casos, "Cerrar sesión" sigue funcionando: no depende de la cuenta, y funciona también mientras carga.
  Acá sí hay "Reintentar" (a diferencia del registro y el login): el pedido no lleva datos sensibles que se borren.
  Después de cerrar sesión, el login **no** muestra "Tu sesión venció": `clear()` no es `expire()`. Si la respuesta de
  un pedido en curso llega después y es un `401`, tampoco: `expire()` solo actúa si el token rechazado es el de la
  sesión actual, y ya no hay ninguna.

- **Sesión vencida: un pedido autenticado responde `401`** (en cualquier pantalla, de cualquiera de los dos servicios):
  1. La app borra el token.
  2. Vuelve al login con "Tu sesión venció. Iniciá sesión de nuevo".
  3. Lo que se estaba haciendo se pierde de la pantalla. Una reserva en curso sigue en turnos y aparece en "Mis
     reservas" (CU-09) al volver a entrar.

  Incluye el `401 USER_NOT_FOUND` de reservar (CU-06). El `401` de `POST /api/authenticate` **no** es este caso: es
  "usuario o contraseña incorrectos" (CU-02).

## Postcondiciones

- **Ver la cuenta:** la app muestra la cuenta, sin efectos en turnos.
- **Cerrar sesión o sesión vencida:** la app no tiene token y muestra el login.

## En la app (MVVM)

- **View:** `AccountTab`, con la cuenta arriba, el botón "Cerrar sesión" y, debajo, el estado del catálogo (CU-11).
  La navegación al login la hace un solo lugar, `App`, que observa `SessionStore`: ningún ViewModel navega al login.
- **ViewModel:** `AccountViewModel` con `AccountUiState` (cuenta, `isLoading`, error), `onOpened()`, `onRetry()` y
  `onLogout()`. La pestaña llama a `onOpened()` desde un `LaunchedEffect(Unit)`. Al volver a pedir, la cuenta anterior
  sigue a la vista hasta que llega la nueva; si el pedido falla, la cuenta anterior deja de verse y queda el error con
  "Reintentar".
- **Lógica sin pantalla:** `accountErrorMessage(error)` (`null` en el `401`, el mensaje común en el resto) y
  `displayName(account)` son funciones puras con test.
- **Model:** `AuthApiService.account()`, que devuelve `ApiResult<Account>` con `login`, `firstName` y `lastName`;
  `SessionStore.clear()`. El `401` de un pedido autenticado lo detecta el código compartido que arma el `ApiResult`
  (sabe qué pedidos van con token) y llama a `SessionStore.expire()`, que deja el aviso de sesión vencida.

## Decisiones del proyecto

- **DPA-03:** el token vive en memoria y un `401` en un endpoint autenticado siempre cierra la sesión.
- **DPA-16 (quién está conectado):** se pide `GET /api/account` al abrir la pestaña, en lugar de recordar el login que
  se escribió (se vería como se tipeó) o de leer el `sub` del JWT (decodificar el token no le toca a la app). Está bajo
  la regla de usuario de `/api/**` en turnos: con un JWT de usuario responde, sin token da `401`.

## Respaldo en las consignas

- Enunciado §3.2: el JWT se usa durante la sesión.
- Enunciado §9: exigir y validar el JWT; un token vencido no da acceso.
- Enunciado §11: consulta sin acceso cruzado entre usuarios comunes (la pestaña muestra cuál está conectado).
- CU-02 de turnos (el token no tiene estado en el servidor); registro, login y cuenta son los de JHipster
  ([`api-rest.md`](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/api-rest.md)).
