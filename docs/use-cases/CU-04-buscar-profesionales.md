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
2. La app hace una primera búsqueda sin filtros: `GET /api/professionals?page=0&size=20`.
3. La app muestra la lista: nombre y apellido, categoría y una marca si el profesional está deshabilitado.
4. El usuario elige filtros y toca "Buscar":
   - **Categoría:** una del selector o "Todas" (`categoryId`).
   - **Nombre:** texto libre de hasta 100 caracteres (`name`). Busca dentro de "nombre apellido", sin distinguir
     mayúsculas.
   - **Estado:** "Habilitados" (por defecto, sin el parámetro: el catálogo toma `true`) o "Deshabilitados"
     (`enabled=false`).
   - **Disponibilidad:** un día de la semana (`day`, de `MONDAY` a `SUNDAY`, en mayúsculas) y, si quiere, una franja
     desde/hasta (`from`, `to`, como `HH:mm`). Significa "atiende ese día en esa franja según sus horarios semanales",
     no "tiene turnos libres" (DP-01 del catálogo); el filtro lo dice: "Atiende los...".
5. La app revisa antes de mandar: la franja necesita un día y "desde" tiene que ser anterior a "hasta".
6. La app manda `GET /api/professionals` con los filtros elegidos, `page=0` y `size=20`, y **reemplaza** la lista.
7. Si quedan páginas (`page + 1 < totalPages`), la app muestra "Cargar más", que pide la página siguiente con los mismos
   filtros y la **agrega** a la lista (DPA-14).
8. El usuario toca un profesional **habilitado** y la app abre su disponibilidad (CU-05). Un profesional deshabilitado
   se muestra, pero no abre nada: "No está atendiendo" (turnos respondería `PROFESSIONAL_DISABLED`).

## Flujos alternativos

- **1a. Las categorías fallan:** la búsqueda funciona igual, sin el filtro de categoría. El selector muestra "No se
  pudieron cargar las categorías" con "Reintentar".
- **5a. Franja sin día, o "desde" no anterior a "hasta":** el filtro muestra el error y no se busca. Son las dos reglas
  combinadas del catálogo (`timeRangeHasDay`, `timeRangeOrdered`).
- **6a. Ningún profesional cumple los filtros:** `200` con la lista vacía. "No hay profesionales con esos filtros".
- **6b. Errores de la búsqueda o de las categorías:**

| Respuesta | Qué ve el usuario |
| --- | --- |
| `503 CATALOG_NOT_INITIALIZED` | "El catálogo todavía no está disponible" y, si vino `Retry-After`, "Probá en N segundos", con "Reintentar" |
| `400 VALIDATION_ERROR` | "Revisá los filtros" (no debería pasar: la app valida antes) |
| `401` | CU-03 (sesión vencida) |
| `403` | "No tenés permiso para esta operación" (el catálogo rechaza un token que no es de usuario; no debería pasar) |
| Sin conexión o sin respuesta (10 s) | "No se pudo conectar con el servicio de catálogo" y "Reintentar". El resto de la app sigue andando: "Mis reservas" depende solo de turnos (enunciado §8) |

- **7a. Llega una búsqueda nueva mientras se carga una página:** gana la última; la respuesta vieja se descarta y no se
  mezclan páginas de dos búsquedas.
- **7b. Entre dos páginas cambió la versión del catálogo** (`catalogVersion` distinto del de la página 0): la app
  reinicia la búsqueda desde la página 0 y avisa "El catálogo se actualizó". Es un caso real: la cátedra publica una
  versión cada hora (a los :19) y el profesional 201 cambia de `enabled` (CU-04 del catálogo), así que dos páginas
  pueden ser de versiones distintas y una página podría repetir o saltear profesionales. Comparar `catalogVersion`
  alcanza porque el catálogo lee la página, los totales y la versión en la misma transacción.

## Postcondiciones

- La app muestra los profesionales que cumplen los filtros, todos de una misma versión del catálogo. No hay efectos.

## En la app (MVVM)

- **View:** `SearchTab` (Voyager `Tab`), con los filtros arriba y la lista con "Cargar más".
- **ViewModel:** `SearchViewModel` con `SearchUiState` (categorías, filtros, profesionales, `page`, `totalPages`,
  `catalogVersion`, `isLoading`, error), `onFilterChanged(...)`, `onSearch()`, `onLoadMore()`, `onRetry()` y
  `onProfessionalSelected(id)`, que emite el evento de navegación a CU-05. La búsqueda en curso es un `Job` que se
  cancela si llega otra (7a).
- **Model:** `CatalogApiService.categories()` y `CatalogApiService.searchProfessionals(filtros, page, size)`. El día
  de la semana es un enum con `UNKNOWN` por defecto.
- **Tests del ViewModel:** búsqueda con filtros, "Cargar más" que agrega, la validación de la franja y el reinicio por
  `catalogVersion` distinto (7b).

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
