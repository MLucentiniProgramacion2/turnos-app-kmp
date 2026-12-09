# CU-11: Ver el estado del catálogo

## Objetivo

Que el usuario vea con qué versión del catálogo se están resolviendo las búsquedas y si la sincronización tiene un
error vigente. También permite mostrar desde la app el estado de la sincronización: inicialización desde snapshot,
actualización incremental y recuperación.

## Actores

- **Principal:** Usuario final.
- **Secundario:** Servicio de catálogo (CU-09 del catálogo).

## Disparador

El usuario abre la pestaña "Cuenta" o toca "Actualizar" en la sección del catálogo.

## Precondiciones

- Hay sesión (CU-02).

## Flujo principal

1. La app manda `GET /api/sync/status` al catálogo.
2. El catálogo responde `200`. Nunca responde `503`, ni siquiera sin datos: es la consulta que explica por qué las
   demás dan `503`.
3. La app muestra, en una sección debajo de la cuenta y de "Cerrar sesión", con "Actualizar":
   - **Una línea de resumen** que compara `localVersion` con `remote.version`:

     | Caso | Resumen |
     | --- | --- |
     | `localVersion` en `null` | "Sin datos todavía" |
     | `remote` en `null` | "Versión X" |
     | `localVersion` mayor que `remote.version` | "Versión X" (la lectura de la versión publicada quedó atrasada respecto de la copia, por ejemplo porque un snapshot aplicó una más nueva: no prueba que esté al día) |
     | Iguales | "Al día (versión X)" y, debajo, "Comprobado el {`remote.checkedAt`}" |
     | `remote.version` mayor | "Hay una versión más nueva (Y)" |

   - **"Se está sincronizando"**, en su propia línea, siempre que `inProgress` sea `true`, sea cual sea el resumen;
   - **Versión publicada por la cátedra:** "Versión publicada: Y (leída el {`remote.checkedAt`})", si vino `remote` y
     las versiones no son iguales (si son iguales, ya lo dice el resumen);
   - **Última sincronización correcta:** `lastSuccess.at`, el camino (`SNAPSHOT` como "Completa", `INCREMENTAL` como
     "Incremental") y el disparador (`KAFKA` "Aviso de la cátedra", `STARTUP` "Arranque", `PERIODIC` "Comprobación
     periódica", `MANUAL` "Manual"), si vino;
   - **Último error:** su tipo en palabras y cuándo, **solo si `lastError.resolved` es `false`**. Si es `true`, se
     muestra apagado como "Error anterior, ya resuelto".

Los instantes se muestran en la zona de atención (DPA-09). Cada grupo (`lastSuccess`, `remote`, `lastError`) viene
entero o `null`, nunca a medias.

## Flujos alternativos

- **2a. Errores:**

| Respuesta | Qué ve el usuario |
| --- | --- |
| `401` | CU-03 (sesión vencida) |
| `403` | "No tenés permiso para esta operación" (no debería pasar) |
| Sin conexión o sin respuesta (10 s) | El mensaje común (DPA-04): "No se pudo conectar con el servicio de catálogo" o "El servicio de catálogo no respondió", con "Reintentar". El resto de la pestaña (la cuenta y "Cerrar sesión") sigue andando |

- **3a. Un tipo de error, un camino o un disparador que la app no conoce:** cae en `UNKNOWN` (DPA-04) y se muestra como
  "Otro error", "Otro camino" u "Otro disparador", sin romper la sección. Los tipos de error que conoce son los de
  `SyncErrorType` del catálogo (`REDIS_UNAVAILABLE`, `SNAPSHOT_FAILED`, `INVALID_CREDENTIALS`, `LOCK_TIMEOUT`,
  `CATEDRA_UNAVAILABLE`, `DATABASE_UNAVAILABLE`, `INCREMENTAL_FAILED`, `INVALID_EVENT`, `EVENT_PROCESSING_FAILED`),
  cada uno con su texto propio.
- **3b. `lastError.description`:** la app no la muestra; usa el tipo. La descripción es para diagnóstico.

## Postcondiciones

- La app muestra el estado de la sincronización. No hay efectos en el catálogo.

## En la app (MVVM)

- **View:** sección de `AccountTab`, debajo de la cuenta y de "Cerrar sesión" (CU-03). Solo dibuja los textos que
  arma `catalogStatusText`; el error vigente va en el color de error y el resuelto, apagado.
- **ViewModel:** `AccountViewModel` (el mismo de CU-03), con el estado del catálogo (`catalogStatus`), su carga
  (`isCatalogStatusLoading`) y su error (`catalogStatusError`) separados de los de la cuenta. `onOpened()` pide la
  cuenta y el estado en paralelo; `onRefreshCatalogStatus()` ("Actualizar" y "Reintentar" de la sección) pide solo el
  estado, y "Reintentar" de la cuenta, solo la cuenta. Con un pedido en curso no manda otro. Mientras recarga, el
  estado anterior sigue a la vista; con un error se va, para que no se lea como actual.
- **Model:** `CatalogApiService.syncStatus()`, con el plazo del catálogo (10 s, DPA-05). `path`, `trigger` y `type`
  son enums con `UNKNOWN` por defecto; el DTO no declara `description`.
- **Lógica sin pantalla** (`CatalogStatusMessages.kt`): el resumen de cinco casos (`versionSummary`), los textos de la
  sección (`catalogStatusText`), los de cada camino, disparador y tipo de error, y el mensaje de error
  (`catalogStatusErrorMessage`).
- **Tests:** el ApiService con `MockEngine` (el cuerpo real, uno con el error vigente, el de sin datos, valores
  desconocidos, el token y el plazo); el resumen en sus cinco casos, "Se está sincronizando" con las versiones iguales,
  con la publicada más nueva y sin `remote`, los instantes en hora de Mendoza y el error vigente contra el resuelto; y
  el ViewModel (el error del catálogo no toca la cuenta ni "Cerrar sesión", y al revés; "Actualizar" pide solo el
  estado; la guarda del pedido en curso; el `401`).

## Decisiones del proyecto

- **DPA-15:** CU-11 entra como sección de la pestaña Cuenta.
- **DPA-04:** los enums del contrato tienen `UNKNOWN`; la app muestra textos propios.

## Respaldo en las consignas

- Enunciado §4.1: informar el estado y los errores de sincronización.
- Enunciado §5.15: informar errores de integración.
- [CU-09 del catálogo](https://github.com/MLucentiniProgramacion2/catalogo-service/blob/develop/docs/use-cases/CU-09-consultar-estado-de-sincronizacion.md)
  (DP-02, DP-05).
