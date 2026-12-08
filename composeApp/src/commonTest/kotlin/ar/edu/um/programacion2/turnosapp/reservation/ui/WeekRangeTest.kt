package ar.edu.um.programacion2.turnosapp.reservation.ui

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeekRangeTest {

    private val today = LocalDate(2026, 12, 7)

    @Test
    fun eachWeekStartsSevenDaysAfterThePreviousOneAndTheLastOneIsCutAtTodayPlusSixty() {
        val cases = listOf(
            0 to (LocalDate(2026, 12, 7) to LocalDate(2026, 12, 13)),
            1 to (LocalDate(2026, 12, 14) to LocalDate(2026, 12, 20)),
            // Cruza el año.
            4 to (LocalDate(2027, 1, 4) to LocalDate(2027, 1, 10)),
            7 to (LocalDate(2027, 1, 25) to LocalDate(2027, 1, 31)),
            // La última: hoy + 56 a hoy + 60, cinco días.
            8 to (LocalDate(2027, 2, 1) to LocalDate(2027, 2, 5)),
        )
        for ((index, range) in cases) {
            val week = weekOf(today, index)!!
            assertEquals(index, week.index)
            assertEquals(range.first, week.from, "semana $index")
            assertEquals(range.second, week.to, "semana $index")
        }
    }

    @Test
    fun theLastWeekHasFiveDaysAndEndsExactlyAtTheHorizon() {
        val last = weekOf(today, LAST_WEEK_INDEX)!!
        assertEquals(8, LAST_WEEK_INDEX)
        assertEquals(5, (last.to.toEpochDays() - last.from.toEpochDays() + 1).toInt())
        assertEquals(today.toEpochDays() + BOOKING_HORIZON_DAYS, last.to.toEpochDays())
    }

    @Test
    fun noWeekStartsBeforeTodayOrAfterTheLastOne() {
        assertNull(weekOf(today, -1))
        assertNull(weekOf(today, 9))
    }

    @Test
    fun onlyTheFirstWeekHasNoPreviousAndOnlyTheLastHasNoNext() {
        for (index in 0..LAST_WEEK_INDEX) {
            val week = weekOf(today, index)!!
            assertEquals(index > 0, week.hasPrevious, "semana $index")
            assertEquals(index < LAST_WEEK_INDEX, week.hasNext, "semana $index")
        }
        assertFalse(weekOf(today, 0)!!.hasPrevious)
        assertTrue(weekOf(today, 0)!!.hasNext)
        assertFalse(weekOf(today, 8)!!.hasNext)
    }

    @Test
    fun noWeekGoesPastTheHorizonForAnyToday() {
        // Cualquier "hoy" del año: ninguna semana pasa de hoy + 60 ni dura más de 7 días, y la 8 siempre tiene cinco.
        var day = LocalDate(2026, 1, 1)
        while (day.year == 2026) {
            for (index in 0..LAST_WEEK_INDEX) {
                val week = weekOf(day, index)!!
                val length = week.to.toEpochDays() - week.from.toEpochDays() + 1
                assertTrue(week.to.toEpochDays() <= day.toEpochDays() + BOOKING_HORIZON_DAYS, "$day semana $index")
                assertTrue(length in 1..7, "$day semana $index")
                if (index == LAST_WEEK_INDEX) assertEquals(5, length.toInt(), "$day semana $index")
            }
            day = LocalDate.fromEpochDays(day.toEpochDays() + 1)
        }
    }
}
