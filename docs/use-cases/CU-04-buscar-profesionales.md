# CU-04: Buscar profesionales

## Objetivo

Que el usuario encuentre un profesional con los cuatro filtros obligatorios (categoría, nombre, estado habilitado y
disponibilidad), resueltos por el catálogo sobre su copia local.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de catálogo (CU-05 y CU-06 del catálogo).

## Disparador

El usuario abre la pestaña "Buscar", la primera después del login.

## Precondiciones

- Hay sesión (CU-02).

## Flujo principal

1. Al abrir la pestaña, la app pide las categorías: `GET /api/categories` al catálogo, **sin** `enabled`, para tener
   todas. Las ordena por nombre para mostrarlas (el catálogo las da por `id`). Una categoría deshabilitada aparece con
   la marca "(deshabilitada)": un profesional habilitado de esa categoría se puede reservar igual (CU-05 del catálogo:
   la cátedra no tiene un error de hold por categoría deshabilitada).
2. La app hace una primera búsqueda sin filtros: `GET /api/professionals?page=0&size=20`. Las categorías y esta
   búsqueda se piden solo la primera vez que aparece la pestaña: al cambiar de pestaña y volver, y al volver de una
   pantalla apilada (la disponibilidad, o "Ir a Mis reservas" y después Buscar), se conservan los filtros y la lista;
   si esa carga falló, queda el error con "Reintentar" (DPA-06).
3. La app muestra la lista en el orden del catálogo (por `id`), sin reordenarla: reordenar cada página por separado
   rompería el orden entre páginas. De cada profesional, nombre y apellido, la categoría (con "(deshabilitada)" si lo
   está) y "No está atendiendo" si el profesional está deshabilitado.
4. El usuario elige filtros y toca "Buscar":
   - **Categoría:** una del selector o "Todas" (`categoryId`).
   - **Nombre:** texto libre (`name`). El campo no acepta más de 100 caracteres y muestra un contador; se recortan los
     espacios de los extremos y vacío no se manda. Busca dentro de "nombre apellido", sin distinguir mayúsculas.
   - **Estado:** "Habilitados" (por defecto, sin el parámetro: el catálogo toma `true`) o "Deshabilitados"
     (`enabled=false`).
   - **Disponibilidad:** un día de la semana (`day`, de `MONDAY` a `SUNDAY`, en mayúsculas) y, si quiere, una franja
     desde/hasta (`from`, `to`, como `HH:mm`). Significa "atiende ese día en esa franja según sus horarios semanales",
     no "tiene turnos libres" (DP-01 del catálogo); el filtro lo dice: "Atiende los...". "Desde" y "hasta" se eligen
     en menús de media hora, deshabilitados sin día; quitar el día los limpia. Cada punta es opcional y se puede
     elegir una sola: la franja queda abierta del otro lado. La franja es semiabierta, `[desde, hasta)`, así que
     "hasta" no ofrece 00:00 ("Cualquier hora" es hasta el final del día).
5. La app revisa antes de mandar: la franja necesita un día y "desde" tiene que ser anterior a "hasta". El error se ve
   en vivo debajo de la franja y "Buscar" se deshabilita mientras esté. La regla está en una función pura, aunque con
   los menús la franja sin día no se pueda armar.
6. La app manda `GET /api/professionals` con los filtros elegidos, `page=0` y `size=20`, y **reemplaza** la lista.
7. Si quedan páginas (`page + 1 < totalPages`), la app muestra "Cargar más", que pide la página siguiente con los mismos
   filtros y la **agrega** a la lista (DPA-14).
8. El usuario toca un profesional **habilitado** y la app abre su disponibilidad (CU-05). Un profesional deshabilitado
   se muestra, pero no abre nada: "No está atendiendo" (turnos respondería `PROFESSIONAL_DISABLED`).

## Flujos alternativos

- **1a. Las categorías fallan:** la búsqueda funciona igual, sin el filtro de categoría: el selector queda en "Todas".
  Debajo se muestra "No se pudieron cargar las categorías", con la causa (el mensaje común, que dice qué servicio
  falló) y "Reintentar".
- **5a. Franja sin día, o "desde" no anterior a "hasta":** el filtro muestra el error y no se busca. Son las dos reglas
  combinadas del catálogo (`timeRangeHasDay`, `timeRangeOrdered`).
- **6a. Ningún profesional cumple los filtros:** `200` con la lista vacía. "No hay profesionales con esos filtros".
- **6b. Errores de la búsqueda o de las categorías:**

| Respuesta | Qué ve el usuario |
| --- | --- |
| `503 CATALOG_NOT_INITIALIZED` | "El catálogo todavía no está disponible" y, si vino `Retry-After`, "Probá en N segundos", con "Reintentar" |
| `400 VALIDATION_ERROR` (solo la búsqueda) | "Revisá los filtros" (no debería pasar: la app valida antes). El `400` de las categorías no trae `code` (`message: error.http.400`) y solo sale con un `enabled` mal escrito, que la app nunca manda: si llegara, cae en el mensaje genérico |
| `401` (sin cuerpo, solo `WWW-Authenticate`) | CU-03 (sesión vencida) |
| `403` | "No tenés permiso para esta operación" (el catálogo rechaza un token de servicio o sin `ROLE_USER`/`ROLE_ADMIN`; no debería pasar) |
| No se pudo conectar | "No se pudo conectar con el servicio de catálogo" y "Reintentar" |
| Sin respuesta (10 s) | "El servicio de catálogo no respondió" y "Reintentar" |

Con el catálogo caído, el resto de la app sigue andando: "Mis reservas" y la cuenta (`GET /api/account`) dependen
solo de turnos (enunciado §8).

- **7a. Llega una búsqueda nueva mientras se carga una página:** gana la última; la respuesta vieja se descarta y no se
  mezclan páginas de dos búsquedas. "Buscar" queda habilitado durante una carga y cancela la página en curso, sea la
  primera de otra búsqueda o un "Cargar más". "Cargar más", "Reintentar" y el reinicio de 7b usan los filtros de la
  última búsqueda hecha, no los que se están editando.
- **7b. Entre dos páginas cambió la versión del catálogo** (`catalogVersion` distinto del de la página 0): la app
  reinicia la búsqueda desde la página 0 y avisa "El catálogo se actualizó". Es un caso real: la cátedra publica una
  versión cada hora (a los :19) y el profesional 201 cambia de `enabled` (CU-04 del catálogo), así que dos páginas
  pueden ser de versiones distintas y una página podría repetir o saltear profesionales. Comparar `catalogVersion`
  alcanza porque el catálogo lee la página, los totales y la versión en la misma transacción. Las categorías no se
  recargan, así que el selector puede ser de una versión anterior; una categoría que ya no existe da la lista vacía,
  no un error (CU-05 del catálogo).

## Postcondiciones

- La app muestra los profesionales que cumplen los filtros, todos de una misma versión del catálogo. No hay efectos.

## En la app (MVVM)

- **View:** `SearchTab` (Voyager `Tab`), con los filtros arriba y la lista con "Cargar más", en un solo `LazyColumn`.
  Los selectores son un botón con un `DropdownMenu` (API estable de Material 3).
- **ViewModel:** `SearchViewModel` con `SearchUiState`: las categorías (ordenadas, con su carga y su error), `draft`
  (los filtros que se están editando), `applied` (los de la última búsqueda hecha), los profesionales, `page`,
  `totalPages`, `catalogVersion`, `loading`, `searchError`, `failedPage` y `catalogUpdated`, más las propiedades
  derivadas `timeRangeError`, `canSearch`, `canLoadMore` e `isEmptyResult`. Eventos: `onOpened()`, uno por filtro
  (`onCategorySelected`, `onNameChanged`, `onStatusSelected`, `onDaySelected`, `onFromSelected`, `onToSelected`),
  `onSearch()`, `onLoadMore()`, `onRetrySearch()` y `onRetryCategories()`. La carga de páginas en curso es un `Job`
  que una búsqueda nueva cancela (7a). Paso 8: `onProfessionalSelected(professional)` deja el evento de una sola vez
  `openAvailability` (el `id`) solo si el profesional está habilitado, y la pestaña lo consume con
  `onAvailabilityOpened()`. Dentro de una pestaña, `LocalNavigator` es el `Navigator` interno del `TabNavigator`
  (nivel 1, medido en el issue #9); la disponibilidad se apila en su `parent`, el raíz, encima de `MainScreen`. A un
  profesional deshabilitado no se le pone `onClick`.
- **Model:** `CatalogApiService.categories()` y `CatalogApiService.searchProfessionals(query, page, size)`. El día es
  un enum propio (`Weekday`, de `MONDAY` a `SUNDAY`) **sin `UNKNOWN`**: la app lo manda y nunca lo recibe, así que no
  hay un valor desconocido que tolerar.
- **Funciones puras:** la validación de la franja, el armado de la consulta, el límite del nombre, las horas de los
  menús, el orden de las categorías y los mensajes de error.
- **Tests:** del `CatalogApiService` con `MockEngine` (los parámetros de cada combinación de filtros, el token y el
  plazo, la lectura con claves extra y cada error); del ViewModel con un servicio falso (carga inicial, 1a, búsqueda
  con filtros, "Cargar más" que agrega y desaparece en la última página, franja inválida sin pedido, 7a con una
  primera página y con un "Cargar más" en curso, el reinicio de 7b, "Cargar más" con filtros editados, lista vacía,
  el `401` sin mensaje propio y "Reintentar", y el paso 8: un habilitado deja el evento una sola vez y un
  deshabilitado no), y de las funciones puras con tablas de casos.

## Decisiones del proyecto

- **DPA-14 (paginación):** "Cargar más" de a 20, que acumula páginas; reinicio si cambia `catalogVersion`.
- **DPA-09:** la franja se manda como `HH:mm` (el catálogo acepta `HH:mm` y `HH:mm:ss`).
- **Estado habilitado:** el filtro ofrece las dos opciones del enunciado. Un profesional deshabilitado se puede ver,
  pero no se puede reservar.

## Respaldo en las consignas

- Enunciado §4.1: filtros por categoría, nombre, estado habilitado y disponibilidad, que deben poder usarse desde la
  interfaz KMP.
- Enunciado §5.7, §6.2 y §11: búsquedas resueltas sobre datos locales y los filtros obligatorios.
- Enunciado §8: el catálogo caído no impide el resto de la app.
- [CU-05](https://github.com/MLucentiniProgramacion2/catalogo-service/blob/develop/docs/use-cases/CU-05-buscar-profesionales.md)
  y [CU-06](https://github.com/MLucentiniProgramacion2/catalogo-service/blob/develop/docs/use-cases/CU-06-listar-categorias.md)
  del catálogo (DP-01, DP-02, DP-03, DP-06).
