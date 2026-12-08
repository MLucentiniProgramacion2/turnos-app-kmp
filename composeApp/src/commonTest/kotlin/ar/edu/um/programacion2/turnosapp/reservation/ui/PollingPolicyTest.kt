@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class PollingPolicyTest {

    private val openedAt = Instant.parse("2026-12-08T03:30:00Z")
    private val expiresAt = Instant.parse("2026-12-08T03:40:14.878006Z")

    private val intermediate = listOf(
        ProcessStatus.CREATING_HOLD, ProcessStatus.HOLD_CREATED, ProcessStatus.WAITING_FOR_PHONE_REQUEST,
        ProcessStatus.PHONE_REQUESTED, ProcessStatus.PHONE_SUBMITTED, ProcessStatus.PHONE_REJECTED, ProcessStatus.UNKNOWN,
    )
    private val settled = listOf(
        ProcessStatus.CONFIRMED, ProcessStatus.CANCELLED, ProcessStatus.EXPIRED, ProcessStatus.INVALID, ProcessStatus.FAILED,
    )

    @Test
    fun theStatesSplitIntoIntermediateAndSettled() {
        assertEquals(ProcessStatus.entries.toSet(), (intermediate + settled).toSet())
        intermediate.forEach { assertEquals(false, it.isSettled, "$it") }
        settled.forEach { assertEquals(true, it.isSettled, "$it") }
    }

    @Test
    fun aSettledProcessStopsAtAnyTimeAndAnIntermediateOneContinuesBeforeTheLimit() {
        for (status in settled) {
            assertEquals(PollDecision.SETTLED, pollDecision(status, expiresAt, openedAt, openedAt), "$status")
            assertEquals(PollDecision.SETTLED, pollDecision(status, expiresAt, openedAt, expiresAt + 1.minutes), "$status")
        }
        // Un estado desconocido es intermedio (3h).
        for (status in intermediate) {
            assertEquals(PollDecision.CONTINUE, pollDecision(status, expiresAt, openedAt, openedAt), "$status")
        }
    }

    /** 3d: el corte es estricto, como `ReconciliationPolicy` de turnos. En el instante exacto se sigue consultando. */
    @Test
    fun withExpiresAtItCutsStrictlyAfterExpiresAtPlusOneMinute() {
        val limit = expiresAt + 1.minutes
        val cases = listOf(
            limit - 1.milliseconds to PollDecision.CONTINUE,
            limit to PollDecision.CONTINUE,
            limit + 1.milliseconds to PollDecision.TIMED_OUT,
        )
        for (status in intermediate) {
            for ((now, expected) in cases) {
                assertEquals(expected, pollDecision(status, expiresAt, openedAt, now), "$status at $now")
            }
        }
        // Con expiresAt manda expiresAt, aunque hayan pasado los 12 minutos desde que se abrió.
        assertEquals(
            PollDecision.CONTINUE,
            pollDecision(ProcessStatus.PHONE_REQUESTED, openedAt + 20.minutes, openedAt, openedAt + 13.minutes),
        )
    }

    /** 3e: sin expiresAt, o sin proceso leído todavía, 12 minutos desde que se abrió, también estricto. */
    @Test
    fun withoutExpiresAtItCutsStrictlyTwelveMinutesAfterOpening() {
        val limit = openedAt + 12.minutes
        val cases = listOf(
            limit - 1.milliseconds to PollDecision.CONTINUE,
            limit to PollDecision.CONTINUE,
            limit + 1.milliseconds to PollDecision.TIMED_OUT,
        )
        for (status in listOf(ProcessStatus.CREATING_HOLD, ProcessStatus.UNKNOWN, null)) {
            for ((now, expected) in cases) {
                assertEquals(expected, pollDecision(status, null, openedAt, now), "$status at $now")
            }
        }
    }
}
