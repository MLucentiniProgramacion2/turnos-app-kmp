@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class AttentionZoneTest {

    @Test
    fun theTestJvmZoneHasAnotherDateThanTheAttentionZone() {
        // Guarda: si la JVM de los tests estuviera en Mendoza (o en una zona con la misma fecha), usar por error la zona
        // del sistema daría el mismo "hoy" y los demás tests no lo detectarían.
        val instant = Instant.parse("2026-12-08T01:18:00Z")
        assertNotEquals(
            attentionDate(instant),
            instant.toLocalDateTime(TimeZone.currentSystemDefault()).date,
            "La JVM de los tests tiene que estar en otra zona que la de atención: sin user.timezone=UTC en " +
                "composeApp/build.gradle.kts, los tests de \"hoy\" quedan ciegos a un uso de la zona del sistema",
        )
    }

    @Test
    fun theDateIsTheOneInMendozaNotInUtc() {
        // Mendoza es UTC-3 todo el año: su medianoche es las 03:00 UTC.
        val cases = listOf(
            "2026-12-08T02:59:59Z" to LocalDate(2026, 12, 7),
            "2026-12-08T02:59:59.999999Z" to LocalDate(2026, 12, 7),
            "2026-12-08T03:00:00Z" to LocalDate(2026, 12, 8),
            "2026-12-08T03:00:01Z" to LocalDate(2026, 12, 8),
            // En UTC ya es 1/1, en Mendoza sigue siendo 31/12.
            "2027-01-01T02:30:00Z" to LocalDate(2026, 12, 31),
            "2027-01-01T03:00:00Z" to LocalDate(2027, 1, 1),
            // A la medianoche UTC, Mendoza está en las 21 del día anterior.
            "2026-12-08T00:00:00Z" to LocalDate(2026, 12, 7),
        )
        for ((instant, expected) in cases) {
            assertEquals(expected, attentionDate(Instant.parse(instant)), instant)
        }
    }

    @Test
    fun todayComesFromTheClockItReceives() {
        val clock = FakeClock(Instant.parse("2026-12-08T01:18:51Z"))
        assertEquals(LocalDate(2026, 12, 7), todayInAttentionZone(clock))

        clock.now = Instant.parse("2026-12-08T03:00:00Z")
        assertEquals(LocalDate(2026, 12, 8), todayInAttentionZone(clock))
    }

    @Test
    fun timesAreShownAsHoursAndMinutes() {
        val cases = listOf(
            LocalTime(9, 0) to "09:00",
            LocalTime(10, 30, 0) to "10:30",
            LocalTime(0, 5) to "00:05",
            LocalTime(23, 59, 59) to "23:59",
        )
        for ((time, expected) in cases) assertEquals(expected, formatTime(time))
    }

    @Test
    fun dayLabelsHaveTheWeekdayAndDayAndMonth() {
        val cases = listOf(
            LocalDate(2026, 12, 7) to "Lun 7/12",
            LocalDate(2026, 12, 8) to "Mar 8/12",
            LocalDate(2026, 12, 9) to "Mié 9/12",
            LocalDate(2026, 12, 10) to "Jue 10/12",
            LocalDate(2026, 12, 11) to "Vie 11/12",
            LocalDate(2026, 12, 12) to "Sáb 12/12",
            LocalDate(2026, 12, 13) to "Dom 13/12",
            LocalDate(2027, 2, 5) to "Vie 5/2",
        )
        for ((date, expected) in cases) assertEquals(expected, formatDayLabel(date))
    }

    @Test
    fun theSummaryDateAlsoHasTheYear() {
        assertEquals("Mar 12/1/2027", formatDayLabelWithYear(LocalDate(2027, 1, 12)))
        assertEquals("Jue 31/12/2026", formatDayLabelWithYear(LocalDate(2026, 12, 31)))
    }

    @Test
    fun instantsAreShownInMendoza() {
        assertEquals("8/12/2026 a las 00:45", formatInstant(Instant.parse("2026-12-08T03:45:59Z")))
        // 02:59Z del 8/12 todavía es el 7/12 en Mendoza.
        assertEquals("7/12/2026 a las 23:59", formatInstant(Instant.parse("2026-12-08T02:59:00Z")))
    }

    @Test
    fun theCountdownRoundsUpAndIsNeverNegative() {
        val cases = listOf(
            10.minutes to "10:00",
            (9.minutes + 59.seconds) to "09:59",
            (59.seconds + 1.milliseconds) to "01:00",
            500.milliseconds to "00:01",
            Duration.ZERO to "00:00",
            (-5).seconds to "00:00",
            75.minutes to "75:00",
        )
        for ((remaining, expected) in cases) assertEquals(expected, formatCountdown(remaining), "$remaining")
    }
}
