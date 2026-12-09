@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.catalog.network.model

import kotlinx.serialization.Serializable
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Respuesta de `GET /api/sync/status` (CU-09 del catálogo, CU-11 de la app). Cada grupo viene entero o `null`, nunca a
 * medias: [localVersion] en `null` es "sin datos", y [remote] queda en `null` hasta la primera lectura de la versión
 * publicada. El catálogo nunca responde `503` acá: es la consulta que explica por qué las demás lo dan.
 */
@Serializable
data class SyncStatus(
    val localVersion: Long? = null,
    val inProgress: Boolean = false,
    val lastSuccess: SyncSuccess? = null,
    val remote: RemoteVersion? = null,
    val lastError: SyncError? = null,
)

/** La última sincronización correcta: cuándo, por qué camino y qué la disparó. */
@Serializable
data class SyncSuccess(
    val at: Instant,
    val path: SyncPath = SyncPath.UNKNOWN,
    val trigger: SyncTrigger = SyncTrigger.UNKNOWN,
)

/** La última versión publicada que leyó el catálogo y cuándo la leyó. */
@Serializable
data class RemoteVersion(
    val version: Long,
    val checkedAt: Instant,
)

/**
 * El último error de sincronización, aunque después haya habido un éxito. [resolved] lo calcula el catálogo: `true` si
 * hubo un éxito o una lectura de la versión publicada posterior. No declara `description`: es para diagnóstico y la app
 * no la muestra (CU-11, 3b); el `Json` ignora las claves que el DTO no tiene.
 */
@Serializable
data class SyncError(
    val at: Instant,
    val type: SyncErrorType = SyncErrorType.UNKNOWN,
    val resolved: Boolean = false,
)

/** El camino de una sincronización. [UNKNOWN] es uno que la app no conoce (DPA-04, CU-11 3a). */
@Serializable
enum class SyncPath { SNAPSHOT, INCREMENTAL, UNKNOWN }

/** Qué disparó una sincronización. [UNKNOWN] es uno que la app no conoce (DPA-04, CU-11 3a). */
@Serializable
enum class SyncTrigger { KAFKA, STARTUP, PERIODIC, MANUAL, UNKNOWN }

/** Los tipos de error del catálogo (`SyncErrorType`). [UNKNOWN] es uno que la app no conoce (DPA-04, CU-11 3a). */
@Serializable
enum class SyncErrorType {
    REDIS_UNAVAILABLE,
    SNAPSHOT_FAILED,
    INVALID_CREDENTIALS,
    LOCK_TIMEOUT,
    CATEDRA_UNAVAILABLE,
    DATABASE_UNAVAILABLE,
    INCREMENTAL_FAILED,
    INVALID_EVENT,
    EVENT_PROCESSING_FAILED,
    UNKNOWN,
}
