@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.core.time

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * La zona horaria de atención (DPA-09, DPT-10 de turnos): las fechas y horas de los turnos son locales de esta zona,
 * y "hoy" es el de esta zona. Es el único lugar de la app que la nombra.
 *
 * La app **nunca** usa la zona del teléfono (`TimeZone.currentSystemDefault()`) para fechas de turnos: un teléfono en
 * otra zona calcularía otro "hoy" y turnos rechazaría el rango (`400 INVALID_DATE_RANGE`).
 */
val ATTENTION_ZONE: TimeZone = TimeZone.of("America/Argentina/Mendoza")

/** La fecha de ese instante en la zona de atención. */
fun attentionDate(instant: Instant): LocalDate = instant.toLocalDateTime(ATTENTION_ZONE).date

/** "Hoy" en la zona de atención, con el reloj que recibe el ViewModel (en los tests, uno falso). */
fun todayInAttentionZone(clock: Clock): LocalDate = attentionDate(clock.now())

/** Una hora como `HH:mm` (DPA-09): así se muestra y así se manda a turnos, sin segundos. */
fun formatTime(time: LocalTime): String = "${twoDigits(time.hour)}:${twoDigits(time.minute)}"

/** Una fecha corta con el día de la semana, como "Mar 15/12" (CU-05, paso 4). */
fun formatDayLabel(date: LocalDate): String = "${weekdayAbbreviation(date.dayOfWeek)} ${formatShortDate(date)}"

/** Una fecha con el día de la semana y el año, como "Mar 12/1/2027": en el resumen de la reserva, que puede ser del año siguiente. */
fun formatDayLabelWithYear(date: LocalDate): String = "${formatDayLabel(date)}/${date.year}"

/** Una fecha como "15/12", sin el año. */
fun formatShortDate(date: LocalDate): String = "${date.day}/${date.month.number}"

private fun weekdayAbbreviation(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "Lun"
    DayOfWeek.TUESDAY -> "Mar"
    DayOfWeek.WEDNESDAY -> "Mié"
    DayOfWeek.THURSDAY -> "Jue"
    DayOfWeek.FRIDAY -> "Vie"
    DayOfWeek.SATURDAY -> "Sáb"
    DayOfWeek.SUNDAY -> "Dom"
}

private fun twoDigits(value: Int): String = value.toString().padStart(2, '0')
