package ar.edu.um.programacion2.turnosapp.reservation.ui

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Hasta qué día ofrece turnos el servicio de turnos: hoy + 60 (`reservation.booking-horizon-days` de turnos, DPT-10).
 * Limitación consciente: la app no lo lee de turnos. Si turnos lo achicara, las últimas semanas le pedirían un rango
 * fuera del horizonte, turnos respondería `400 INVALID_DATE_RANGE` y el usuario vería "Revisá la fecha y la hora del
 * teléfono" (la fila de ese `code` en CU-05), que en ese caso apunta mal: el problema no estaría en el teléfono. Si lo
 * agrandara, la app solo ofrecería menos días de los que hay.
 */
const val BOOKING_HORIZON_DAYS = 60

/** Días de una semana de la disponibilidad: el máximo de un pedido a turnos (DPT-10). */
const val DAYS_PER_WEEK = 7

/** La última semana: la 8, que empieza en hoy + 56 y se recorta en hoy + 60 (cinco días). No hay semana 9. */
const val LAST_WEEK_INDEX = BOOKING_HORIZON_DAYS / DAYS_PER_WEEK

/**
 * Una semana de la disponibilidad (DPA-09): la número [index] contada desde hoy, de [from] a [to], los dos incluidos.
 */
data class Week(val index: Int, val from: LocalDate, val to: LocalDate) {
    /** La semana 0 empieza hoy: no se puede ir antes (turnos no acepta fechas pasadas). */
    val hasPrevious: Boolean get() = index > 0

    /** La última recortada en hoy + 60 no tiene siguiente. */
    val hasNext: Boolean get() = index < LAST_WEEK_INDEX
}

/**
 * La semana [index] para ese [today] (CU-05, pasos 1 y 6): de hoy + 7·index a hoy + 7·index + 6, sin pasar de hoy + 60.
 * `null` si el índice no existe (negativo o mayor que [LAST_WEEK_INDEX]).
 *
 * La semana se guarda como índice y las fechas se calculan con el "hoy" de cada pedido: si pasó la medianoche con la
 * pantalla abierta, la misma semana corre un día y nunca pide un `from` pasado.
 */
fun weekOf(today: LocalDate, index: Int): Week? {
    if (index !in 0..LAST_WEEK_INDEX) return null
    val from = today.plus(DatePeriod(days = index * DAYS_PER_WEEK))
    val fullWeekEnd = from.plus(DatePeriod(days = DAYS_PER_WEEK - 1))
    val horizon = today.plus(DatePeriod(days = BOOKING_HORIZON_DAYS))
    return Week(index = index, from = from, to = minOf(fullWeekEnd, horizon))
}
