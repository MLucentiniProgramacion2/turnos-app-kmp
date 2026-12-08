package ar.edu.um.programacion2.turnosapp.reservation

import ar.edu.um.programacion2.turnosapp.reservation.network.model.Availability
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityCategory
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityDay
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityProfessional
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Slot
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/**
 * La respuesta real de `GET /api/professionals/202/availability?from=2026-12-07&to=2026-12-13`, medida con `curl -i`
 * contra el turnos local el 2026-12-07 (issue #9). Sin cambios: así responde turnos.
 */
const val REAL_AVAILABILITY_BODY = """{"professional":{"id":202,"firstName":"Martin","lastName":"Rivas","category":{"id":101,"name":"Cardiologia","enabled":true}},"from":"2026-12-07","to":"2026-12-13","timeZone":"America/Argentina/Mendoza","days":[{"date":"2026-12-07","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-08","status":"AVAILABLE","slots":[{"startTime":"11:30:00","endTime":"12:00:00"},{"startTime":"12:00:00","endTime":"12:30:00"},{"startTime":"12:30:00","endTime":"13:00:00"},{"startTime":"13:00:00","endTime":"13:30:00"},{"startTime":"13:30:00","endTime":"14:00:00"},{"startTime":"14:00:00","endTime":"14:30:00"}]},{"date":"2026-12-09","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-10","status":"AVAILABLE","slots":[{"startTime":"18:30:00","endTime":"19:00:00"},{"startTime":"19:30:00","endTime":"20:00:00"},{"startTime":"20:00:00","endTime":"20:30:00"},{"startTime":"20:30:00","endTime":"21:00:00"}]},{"date":"2026-12-11","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-12","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-13","status":"NO_SCHEDULE","slots":[]}]}"""

/** Una semana de 7 días desde [from], todos con [status] salvo los de [overrides]. */
fun availability(
    from: LocalDate,
    days: Int = 7,
    status: DayStatus = DayStatus.NO_SCHEDULE,
    overrides: Map<Int, DayStatus> = emptyMap(),
) = Availability(
    professional = AvailabilityProfessional(202, "Martin", "Rivas", AvailabilityCategory(101, "Cardiologia", true)),
    from = from,
    to = from.plus(DatePeriod(days = days - 1)),
    timeZone = "America/Argentina/Mendoza",
    days = (0 until days).map { offset ->
        val dayStatus = overrides[offset] ?: status
        AvailabilityDay(
            date = from.plus(DatePeriod(days = offset)),
            status = dayStatus,
            slots = if (dayStatus == DayStatus.AVAILABLE) listOf(Slot(LocalTime(10, 0), LocalTime(10, 30))) else emptyList(),
        )
    },
)
