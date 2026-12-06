# CU-02: Iniciar sesión

## Objetivo

Que el usuario obtenga el JWT que la app usa durante la sesión para llamar a turnos y al catálogo.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-02 de turnos, autenticación de JHipster).

## Disparador

El usuario abre la app (no hay sesión), vuelve de registrarse (CU-01) o la sesión terminó (CU-03).

## Precondiciones

- La cuenta existe y está activa (CU-01).

## Flujo principal

1. La app muestra usuario y contraseña.
2. El usuario los completa y toca "Ingresar".
3. La app manda `POST /api/authenticate` a turnos, **sin** `Authorization`, con `username`, `password` y
   `rememberMe: false`.
4. Turnos responde `200` con `{ "id_token": "..." }`.
5. La app guarda el token **en memoria** (`SessionStore`) y borra la contraseña del estado (DPA-03, DPA-10).
6. La app reemplaza toda la pila por `MainScreen`, en la pestaña "Buscar" (CU-04). "Atrás" no vuelve al login.
7. Desde ahí, cada pedido a turnos y al catálogo lleva `Authorization: Bearer <token>`, salvo registro y login.

## Flujos alternativos

- **2a. Falta el usuario o la contraseña:** el botón no manda nada.

| Respuesta (paso 4) | Qué ve el usuario |
| --- | --- |
| `401` | "Usuario o contraseña incorrectos". No dice cuál de los dos falló (turnos tampoco). Se borra la contraseña. **No** es una sesión vencida: este `401` no pasa por CU-03 |
| `400 VALIDATION_ERROR` (por ejemplo, una contraseña de menos de 4 caracteres, que `LoginVM` rechaza antes de buscar el usuario) | "Usuario o contraseña incorrectos": una contraseña así nunca es válida, y el mensaje no revela nada más |
| Otro error, sin conexión o sin respuesta | El mensaje de la tabla de errores del [README](README.md#errores-dpa-04). Debajo: "Escribí la contraseña de nuevo para reintentar", sin botón "Reintentar": reintentar es volver a ingresar, porque la contraseña no se guarda ni para eso (DPA-10). El login no tiene efectos: reintentar es seguro |

- **4a. El `401` trae cuerpo:** a diferencia de los `401` del filtro de seguridad, este lo arma el
  `ExceptionTranslator` de turnos (`BadCredentialsException`) con `problem+json` y sin `code`. Se decide solo por el
  status.

## Postcondiciones

- **De éxito:** la app tiene el token en memoria y muestra la pantalla principal.
- **De fallo:** no hay token; la app sigue en el login, sin la contraseña.

## En la app (MVVM)

- **View:** `LoginScreen`, la pantalla inicial del `Navigator`.
- **ViewModel:** `LoginViewModel` con `LoginUiState` (usuario, contraseña, `isSubmitting`, error, si va la indicación
  para reintentar y el aviso de sesión vencida, que sigue a `SessionStore.expired`), `onUsernameChanged`,
  `onPasswordChanged` y `onSubmit()`. Al guardar el token en `SessionStore`, `App` cambia a `MainScreen`: el ViewModel
  no navega. La contraseña sale del estado al mandar el pedido, y mientras `isSubmitting` un segundo `onSubmit()` no
  manda otro. Los campos de texto toman el valor del `UiState`, nunca de un `rememberSaveable` (DPA-10).
- **Lógica sin pantalla:** `loginError(error)`, función pura con test, decide el mensaje y si va la indicación para
  reintentar.
- **Model:** `AuthApiService.authenticate(LoginRequest)`, que devuelve `ApiResult<String>` con el token. El
  `toString()` de `LoginRequest` y de `Session` no muestran la contraseña ni el token.
- **El token lo agrega un solo lugar:** el `HttpClient` compartido lee `SessionStore`. Así ningún pedido autenticado
  sale sin token y ninguno de registro o login sale con uno (lo prueba un test con `MockEngine`).

## Decisiones del proyecto

- **DPA-03 (token en memoria):** no se guarda en el teléfono. `rememberMe` va en `false` a propósito: un token de 30
  días no tiene sentido si no se guarda; sin él, turnos lo emite por 24 h. **Limitación documentada:** al cerrar la app
  hay que volver a iniciar sesión; guardarlo cifrado en Android quedó descartado por alcance.
- **DPA-10:** ni la contraseña ni el token van a un log.

## Respaldo en las consignas

- Enunciado §3.2: el backend emite un JWT que la interfaz usa durante la sesión.
- Enunciado §5.1: autenticar a cada usuario final.
- Enunciado §9: emitir el JWT al autenticar, exigirlo en las APIs protegidas, no exponer tokens.
- Contrato §2: el JWT técnico de la cátedra nunca llega a la app; el de la app es otro.
- [CU-02 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-02-iniciar-sesion.md);
  DP-02 del catálogo (el catálogo acepta el mismo JWT).
