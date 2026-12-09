@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.account.ui

import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncErrorType
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncPath
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncStatus
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncTrigger
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.time.formatInstant
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import kotlin.time.ExperimentalTime

/** El aviso de que hay una sincronización corriendo: va en su propia línea, sea cual sea la versión (CU-11, paso 3). */
const val SYNCING_TEXT = "Se está sincronizando"

/**
 * La sección del estado del catálogo ya en palabras (CU-11, paso 3): la vista solo la dibuja. Los instantes van en la
 * zona de atención (DPA-09).
 */
data class CatalogStatusText(
    /** La línea de resumen ([versionSummary]). */
    val summary: String,
    /** "Comprobado el ...": solo cuando la versión local y la publicada son iguales. */
    val checkedAt: String?,
    /** Si va [SYNCING_TEXT]. */
    val syncing: Boolean,
    /** La versión publicada y cuándo se leyó, si vino y no lo dice ya el resumen (con versiones iguales lo dice). */
    val published: String?,
    /** La última sincronización correcta, si vino. */
    val lastSuccess: String?,
    /** El último error, si vino: vigente o ya resuelto ([lastErrorResolved]). */
    val lastError: String?,
    /** El último error está resuelto: se muestra apagado. */
    val lastErrorResolved: Boolean,
)

/**
 * La línea de resumen, sin mirar `inProgress` (eso va en su propia línea):
 * - sin versión local: "Sin datos todavía";
 * - sin versión publicada leída, o con la local más nueva que la publicada leída: "Versión X". En el segundo caso la
 *   lectura de la versión publicada quedó atrasada respecto de la copia (por ejemplo, un snapshot aplicó una versión
 *   más nueva), así que no prueba nada sobre la local y no se dice que está al día;
 * - iguales: "Al día (versión X)", con cuándo se comprobó ([CatalogStatusText.checkedAt]);
 * - la publicada más nueva: "Hay una versión más nueva (Y)".
 */
fun versionSummary(status: SyncStatus): String {
    val local = status.localVersion ?: return "Sin datos todavía"
    val remote = status.remote
    return when {
        remote == null || local > remote.version -> "Versión $local"
        local == remote.version -> "Al día (versión $local)"
        else -> "Hay una versión más nueva (${remote.version})"
    }
}

/** El estado del catálogo en palabras (CU-11, paso 3). */
fun catalogStatusText(status: SyncStatus): CatalogStatusText {
    val remote = status.remote
    val upToDate = remote != null && status.localVersion == remote.version
    return CatalogStatusText(
        summary = versionSummary(status),
        checkedAt = if (upToDate) "Comprobado el ${formatInstant(remote.checkedAt)}" else null,
        syncing = status.inProgress,
        published = if (remote != null && !upToDate) {
            "Versión publicada: ${remote.version} (leída el ${formatInstant(remote.checkedAt)})"
        } else {
            null
        },
        lastSuccess = status.lastSuccess?.let {
            "Última sincronización correcta: ${formatInstant(it.at)} (${pathText(it.path)}, ${triggerText(it.trigger)})"
        },
        lastError = status.lastError?.let {
            val label = if (it.resolved) "Error anterior, ya resuelto" else "Último error"
            "$label: ${syncErrorText(it.type)} (${formatInstant(it.at)})"
        },
        lastErrorResolved = status.lastError?.resolved == true,
    )
}

/** El camino de la última sincronización correcta. */
fun pathText(path: SyncPath): String = when (path) {
    SyncPath.SNAPSHOT -> "Completa"
    SyncPath.INCREMENTAL -> "Incremental"
    SyncPath.UNKNOWN -> "Otro camino"
}

/** Qué disparó la última sincronización correcta. */
fun triggerText(trigger: SyncTrigger): String = when (trigger) {
    SyncTrigger.KAFKA -> "Aviso de la cátedra"
    SyncTrigger.STARTUP -> "Arranque"
    SyncTrigger.PERIODIC -> "Comprobación periódica"
    SyncTrigger.MANUAL -> "Manual"
    SyncTrigger.UNKNOWN -> "Otro disparador"
}

/** El tipo de error en palabras. La `description` del catálogo no se muestra: es para diagnóstico (CU-11, 3b). */
fun syncErrorText(type: SyncErrorType): String = when (type) {
    SyncErrorType.REDIS_UNAVAILABLE -> "No se pudo leer la versión publicada por la cátedra"
    SyncErrorType.SNAPSHOT_FAILED -> "Falló la copia completa del catálogo"
    SyncErrorType.INVALID_CREDENTIALS -> "La cátedra rechazó las credenciales del servicio"
    SyncErrorType.LOCK_TIMEOUT -> "Otra sincronización seguía en curso"
    SyncErrorType.CATEDRA_UNAVAILABLE -> "La cátedra no respondió"
    SyncErrorType.DATABASE_UNAVAILABLE -> "La base de datos del catálogo no respondió"
    SyncErrorType.INCREMENTAL_FAILED -> "Falló una actualización incremental"
    SyncErrorType.INVALID_EVENT -> "Se descartó un aviso de la cátedra ilegible o incompleto"
    SyncErrorType.EVENT_PROCESSING_FAILED -> "Se descartó un aviso de la cátedra después de varios intentos"
    SyncErrorType.UNKNOWN -> "Otro error"
}

/**
 * CU-11, 2a. El 401 no tiene mensaje propio: el código compartido ya cerró la sesión y `App` vuelve al login. El resto,
 * el mensaje común, con "Reintentar": sin conexión y sin respuesta se distinguen, y los dos nombran al catálogo.
 */
fun catalogStatusErrorMessage(error: ApiError): String? =
    if (error is ApiError.Http && error.status == 401) null else commonErrorMessage(error)
