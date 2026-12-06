# CU-01: Registrarse

## Objetivo

Que una persona cree su cuenta desde la app y quede lista para iniciar sesión, sin verificar el correo.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de turnos (CU-01 de turnos, registro de JHipster).

## Disparador

En la pantalla de login, el usuario toca "Crear cuenta".

## Precondiciones

- Ninguna: el registro es público y el pedido no lleva token.

## Flujo principal

1. La app muestra el formulario: usuario, contraseña, repetir contraseña, nombre, apellido, email y "URL de tu foto
   (opcional)".
2. El usuario completa los datos y toca "Registrarme".
3. La app revisa lo que puede revisar sin el servidor, para avisar antes de mandar:
   - usuario: de 3 a 50 caracteres (DPT-20). Los caracteres admitidos los decide turnos (ver 4d);
   - contraseña: de 4 a 100 caracteres, y las dos iguales;
   - nombre y apellido: de 2 a 50 caracteres (DPT-02);
   - email: con forma de email, de 5 a 254 caracteres;
   - URL de la foto: hasta 256 caracteres.

   Cada campo con error muestra su mensaje y no se manda nada. Usuario, nombre, apellido, email y URL se recortan
   (sin espacios al principio ni al final) antes de revisarlos y de mandarlos; las contraseñas, nunca.
4. La app manda `POST /api/register` a turnos, **sin** `Authorization`, con `login`, `password`, `firstName`,
   `lastName`, `email`, `langKey: "es"` y, solo si se completó, `imageUrl`.
5. Turnos responde `201 Created`, sin cuerpo útil para la app. Turnos guarda el usuario (y el email) en minúsculas y
   en el login lo compara sin distinguir mayúsculas: `Ana_P` puede iniciar sesión como `Ana_P` o `ana_p`, y en Cuenta
   (CU-03) se ve `ana_p`.
6. La app vuelve al login con el usuario ya cargado y muestra "Cuenta creada. Ya podés iniciar sesión". Las dos
   contraseñas salieron del estado al mandar el pedido (DPA-10), como en el login. Si se había llegado al registro
   desde un login con "Tu sesión venció", ese aviso no se muestra en este login (tampoco después de un intento
   fallido): se ve uno solo, el de la cuenta creada. `SessionStore` no cambia; lo decide el `LoginViewModel`.

La URL de la foto solo se guarda en turnos: la app no carga ni muestra la imagen en ningún lado.

## Flujos alternativos

- **3a. Un dato no cumple las reglas:** el campo muestra el error y no se manda nada. Las contraseñas quedan, porque no
  hubo pedido. Al cambiar un campo, su error deja de mostrarse.
- **4a. Turnos rechaza el pedido** (paso 5). JHipster no pone `code` en tres de estos errores: se reconocen por el final
  de `type` (DPA-04).

| Respuesta | Qué ve el usuario |
| --- | --- |
| `400`, `type` termina en `/login-already-used` | En el campo usuario: "Ese usuario ya existe" |
| `400`, `type` termina en `/email-already-used` | En el campo email: "Ese email ya está registrado" |
| `400 VALIDATION_ERROR` con `fieldErrors` | Cada campo del formulario nombrado en un `fieldError` (por su `field`: `login`, `password`, `firstName`, `lastName`, `email`, `imageUrl`) se marca con el mensaje **propio** de la app para ese campo, nunca con el `message` del servidor. `langKey` (fijo en `"es"`, no es un campo del formulario) y cualquier `field` desconocido muestran "Revisá los datos" |
| `400`, `type` termina en `/invalid-password` | En el campo contraseña: "La contraseña tiene que tener de 4 a 100 caracteres" |
| Otro error, sin conexión o sin respuesta | El mensaje de la tabla de errores del [README](README.md#errores-dpa-04). Debajo: "Escribí las contraseñas de nuevo para reintentar", sin botón "Reintentar": como en el login (CU-02), reintentar es volver a tocar "Registrarme", porque las contraseñas no se guardan ni para eso (DPA-10) |

- **4b. La contraseña corta llega como `VALIDATION_ERROR`, no como `/invalid-password`.** `ManagedUserVM` valida
  `@Size(4, 100)` con `@Valid`, que corre antes que el controller: el `fieldError` de `password` es el caso real.
  `/invalid-password` solo aparece si la contraseña llega vacía, y se mapea igual por las dudas.
- **4c. `VALIDATION_ERROR` trae `code` también en el registro:** el `ExceptionTranslator` de turnos se lo agrega a toda
  validación de cuerpo. Los únicos sin `code` son los tres de `type`.
- **4d. El patrón del usuario lo decide turnos.** `LOGIN_REGEX` acepta letras, números y `_ . @ -`, y también logins
  con forma de email (con `+`, `!` y otros). Validarlo más estricto en la app rechazaría logins válidos; si no cumple,
  llega como `fieldError` de `login`: "Ese usuario tiene caracteres que no se aceptan".
- **5a. El `201` se perdió** (sin respuesta): la cuenta puede haberse creado. Un reintento responde
  `/login-already-used`, y el usuario puede probar iniciar sesión. El registro no deja nada a medias.
- **Después de un rechazo, las contraseñas están vacías:** si se vuelve a tocar "Registrarme" sin escribirlas, la
  validación local marca "Escribí una contraseña" y "Repetí la contraseña", y no se manda nada.

## Postcondiciones

- **De éxito:** existe la cuenta, activa y con `ROLE_USER`, y la app está en el login con el usuario cargado.
- **De fallo:** no se creó la cuenta (salvo 5a) y el usuario sigue en el formulario con los datos cargados, menos las
  contraseñas.

## En la app (MVVM)

- **View:** `RegisterScreen`, apilada sobre `LoginScreen` con "Crear cuenta". Al crear la cuenta reemplaza la pila
  por un `LoginScreen(prefilledUsername, accountCreated = true)`: "atrás" no vuelve al formulario. Los campos toman el
  valor del `UiState`, nunca de un `rememberSaveable` (DPA-10). "Listo" en el último campo hace lo mismo que
  "Registrarme".
- **ViewModel:** `RegisterViewModel` con `RegisterUiState` (el `RegisterForm`, error por campo, `isSubmitting`, mensaje
  general y si va la indicación para reintentar) y una función por evento (`onLoginChanged(text)`,
  `onPasswordChanged(text)`, ..., `onSubmit()`). La vuelta al login con el usuario cargado sale como un evento de una
  sola vez: `registeredLogin`, que la pantalla consume y limpia con `onRegisteredHandled()`. Mientras `isSubmitting`, un
  segundo `onSubmit()` no manda otro pedido.
- **Model:** `AuthApiService.register(RegisterRequest)`, que devuelve `ApiResult<Unit>`. El DTO `RegisterRequest` no
  tiene `imageUrl` si está vacía y su `toString()` no muestra la contraseña.
- **Lógica sin pantalla:** `validateRegistration(form)` y `registerFailure(error)` (el final de `type`, los
  `fieldErrors` a errores por campo y el resto al mensaje común) son funciones puras con tests parametrizados.

## Decisiones del proyecto

- **DPA-04:** el registro se decide por `type` en los tres errores sin `code`, y por `code` y `field` en
  `VALIDATION_ERROR`.
- **DPA-10:** la contraseña no va a ningún log y se borra del estado después del pedido.
- **`langKey` fijo en `"es"`:** la app está en español y no ofrece otro idioma. Se manda igual, porque el enunciado lo
  incluye en el registro.
- **`imageUrl` opcional:** el formulario lo ofrece para cumplir el enunciado §3.2, pero la app no lo usa.

## Respaldo en las consignas

- Enunciado §3.2: registro desde KMP con `login`, `password`, `firstName`, `lastName`, `email`, `imageUrl` (opcional) y
  `langKey`; activo inmediatamente; los campos internos los administra el backend.
- Enunciado §5.1: registrar a cada usuario final.
- Enunciado §9: validar los datos en cada límite; no exponer contraseñas en logs.
- Contrato §13: decidir por `status` y `code`, nunca por `detail`.
- [CU-01 de turnos](https://github.com/MLucentiniProgramacion2/turnos-service/blob/develop/docs/use-cases/CU-01-registrarse.md)
  (DPT-02, DPT-20).
