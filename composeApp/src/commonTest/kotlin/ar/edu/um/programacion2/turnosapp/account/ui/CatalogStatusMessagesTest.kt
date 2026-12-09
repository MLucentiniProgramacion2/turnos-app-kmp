@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.account.ui

import ar.edu.um.programacion2.turnosapp.catalog.network.model.RemoteVersion
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncError
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncErrorType
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncPath
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncStatus
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncSuccess
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncTrigger
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class CatalogStatusMessagesTest {

    // 23:00 UTC es 20:00 en Mendoza (UTC-3, sin horario de verano).
    private val checkedAt = Instant.parse("2026-12-08T23:00:02.764715Z")

    private fun status(local: Long?, remote: Long?, inProgress: Boolean = false) = SyncStatus(
        localVersion = local,
        inProgress = inProgress,
        remote = remote?.let { RemoteVersion(it, checkedAt) },
    )

    @Test
    fun theFiveCasesOfTheSummary() {
        val cases: List<Pair<SyncStatus, String>> = listOf(
            status(local = null, remote = null) to "Sin datos todavía",
            status(local = null, remote = 830) to "Sin datos todavía",
            status(local = 830, remote = null) to "Versión 830",
            status(local = 831, remote = 830) to "Versión 831",
            status(local = 830, remote = 830) to "Al día (versión 830)",
            status(local = 829, remote = 830) to "Hay una versión más nueva (830)",
        )
        for ((status, expected) in cases) assertEquals(expected, versionSummary(status), status.toString())
    }

    @Test
    fun onlyEqualVersionsSayWhenItWasCheckedAndThenThePublishedLineIsNotRepeated() {
        val upToDate = catalogStatusText(status(local = 830, remote = 830))
        assertEquals("Comprobado el 8/12/2026 a las 20:00", upToDate.checkedAt)
        assertNull(upToDate.published)

        for (status in listOf(status(831, 830), status(829, 830), status(null, 830))) {
            val text = catalogStatusText(status)
            assertNull(text.checkedAt, status.toString())
            assertEquals(
                "Versión publicada: 830 (leída el 8/12/2026 a las 20:00)",
                text.published,
                status.toString(),
            )
        }
        val withoutRemote = catalogStatusText(status(830, null))
        assertNull(withoutRemote.checkedAt)
        assertNull(withoutRemote.published)
    }

    @Test
    fun syncingGoesOnItsOwnLineWithEqualVersions() {
        val text = catalogStatusText(status(local = 830, remote = 830, inProgress = true))
        assertTrue(text.syncing)
        assertEquals("Al día (versión 830)", text.summary)
        assertEquals("Comprobado el 8/12/2026 a las 20:00", text.checkedAt)
    }

    @Test
    fun syncingGoesOnItsOwnLineWithANewerPublishedVersionWithoutRepeatingIt() {
        val text = catalogStatusText(status(local = 829, remote = 830, inProgress = true))
        assertTrue(text.syncing)
        assertEquals("Hay una versión más nueva (830)", text.summary)
        assertFalse(SYNCING_TEXT in text.summary)

        assertFalse(catalogStatusText(status(local = 829, remote = 830, inProgress = false)).syncing)
    }

    @Test
    fun syncingGoesOnItsOwnLineWithoutAPublishedVersion() {
        val text = catalogStatusText(status(local = 830, remote = null, inProgress = true))
        assertTrue(text.syncing)
        assertEquals("Versión 830", text.summary)
    }

    @Test
    fun theLastSuccessWithItsPathAndTrigger() {
        val text = catalogStatusText(
            SyncStatus(
                localVersion = 830,
                lastSuccess = SyncSuccess(
                    Instant.parse("2026-12-08T22:20:59.974222Z"),
                    SyncPath.INCREMENTAL,
                    SyncTrigger.KAFKA,
                ),
            ),
        )
        assertEquals(
            "Última sincronización correcta: 8/12/2026 a las 19:20 (Incremental, Aviso de la cátedra)",
            text.lastSuccess,
        )
        assertNull(catalogStatusText(SyncStatus(localVersion = 830)).lastSuccess)
    }

    @Test
    fun anUnresolvedErrorIsCurrentAndAResolvedOneIsShownAsPrevious() {
        val at = Instant.parse("2026-12-08T21:06:38.272571Z")
        val current =
            catalogStatusText(SyncStatus(lastError = SyncError(at, SyncErrorType.LOCK_TIMEOUT, resolved = false)))
        assertEquals("Último error: Otra sincronización seguía en curso (8/12/2026 a las 18:06)", current.lastError)
        assertFalse(current.lastErrorResolved)

        val previous =
            catalogStatusText(SyncStatus(lastError = SyncError(at, SyncErrorType.REDIS_UNAVAILABLE, resolved = true)))
        assertEquals(
            "Error anterior, ya resuelto: No se pudo leer la versión publicada por la cátedra (8/12/2026 a las 18:06)",
            previous.lastError,
        )
        assertTrue(previous.lastErrorResolved)

        val none = catalogStatusText(SyncStatus())
        assertNull(none.lastError)
        assertFalse(none.lastErrorResolved)
    }

    @Test
    fun everyKnownValueHasItsOwnTextAndUnknownOnesHaveAGenericOne() {
        val errors = SyncErrorType.entries.map(::syncErrorText)
        assertEquals(errors.size, errors.toSet().size, "cada tipo de error con su texto")
        assertEquals("Otro error", syncErrorText(SyncErrorType.UNKNOWN))

        assertEquals(
            listOf("Completa", "Incremental", "Otro camino"),
            SyncPath.entries.map(::pathText),
        )
        assertEquals(
            listOf("Aviso de la cátedra", "Arranque", "Comprobación periódica", "Manual", "Otro disparador"),
            SyncTrigger.entries.map(::triggerText),
        )
    }

    @Test
    fun theErrorsOfTheSection() {
        val cases: List<Pair<ApiError, String?>> = listOf(
            ApiError.Http(Service.CATALOGO, 401, null, null) to null,
            ApiError.Http(Service.CATALOGO, 403, null, null) to "No tenés permiso para esta operación",
            ApiError.CouldNotConnect(Service.CATALOGO) to "No se pudo conectar con el servicio de catálogo",
            ApiError.NoResponse(Service.CATALOGO) to "El servicio de catálogo no respondió",
            ApiError.Http(Service.CATALOGO, 500, null, null) to "El servicio de catálogo tuvo un error. Probá de nuevo",
        )
        for ((error, expected) in cases) assertEquals(expected, catalogStatusErrorMessage(error), error.toString())
    }
}
