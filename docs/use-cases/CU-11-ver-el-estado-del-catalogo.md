# CU-11: Ver el estado del catálogo (opcional)

## Objetivo

Que el usuario vea con qué versión del catálogo se están resolviendo las búsquedas y si la sincronización tiene un
error vigente. Sirve sobre todo para mostrar desde la app las evidencias de sincronización: inicialización desde
snapshot, actualización incremental y recuperación.

Es opcional: es lo último que se implementa y lo primero que se recorta si el tiempo aprieta (DPA-15).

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
3. La app muestra:
   - **Versión local:** `localVersion`, o "Sin datos todavía" si es `null`;
   - **Versión publicada por la cátedra:** `remote.version` y cuándo se comprobó (`remote.checkedAt`), si vino;
   - **Sincronizando ahora:** si `inProgress` es `true`;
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
| Sin conexión o sin respuesta (10 s) | "No se pudo conectar con el servicio de catálogo", con "Reintentar". El resto de la pestaña (la cuenta y "Cerrar sesión") sigue andando |

- **3a. Un tipo de error, un camino o un disparador que la app no conoce:** cae en `UNKNOWN` (DPA-04) y se muestra como
  "Otro error", "Otro camino" u "Otro disparador", sin romper la sección. Los tipos de error que conoce son los de
  `SyncErrorType` del catálogo (`REDIS_UNAVAILABLE`, `SNAPSHOT_FAILED`, `INVALID_CREDENTIALS`, `LOCK_TIMEOUT`,
  `CATEDRA_UNAVAILABLE`, `DATABASE_UNAVAILABLE`, `INCREMENTAL_FAILED`, `INVALID_EVENT`, `EVENT_PROCESSING_FAILED`),
  cada uno con su texto propio.
- **3b. `lastError.description`:** la app no la muestra; usa el tipo. La descripción es para diagnóstico.

## Postcondiciones

- La app muestra el estado de la sincronización. No hay efectos en el catálogo.

## En la app (MVVM)

- **View:** sección de `AccountTab`, debajo de la cuenta y de "Cerrar sesión" (CU-03).
- **ViewModel:** `AccountViewModel` (el mismo de CU-03), con el estado del catálogo, su `isLoading` y su error separados
  de los de la cuenta, y la función `onRefreshCatalogStatus()`.
- **Model:** `CatalogApiService.syncStatus()`. `path`, `trigger` y `type` son enums con `UNKNOWN` por defecto.

## Decisiones del proyecto

- **DPA-15:** CU-11 entra como sección de la pestaña Cuenta; es opcional.
- **DPA-04:** los enums del contrato tienen `UNKNOWN`; la app muestra textos propios.

## Respaldo en las consignas

- Enunciado §4.1: informar el estado y los errores de sincronización.
- Enunciado §5.15: informar errores de integración.
- Enunciado §11: inicialización desde snapshot, actualización incremental y recuperación, visibles desde la app.
- [CU-09 del catálogo](https://github.com/MLucentiniProgramacion2/catalogo-service/blob/develop/docs/use-cases/CU-09-consultar-estado-de-sincronizacion.md)
  (DP-02, DP-05).
