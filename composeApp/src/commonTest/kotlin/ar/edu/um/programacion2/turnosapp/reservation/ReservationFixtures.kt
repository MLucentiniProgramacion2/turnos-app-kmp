@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation

import ar.edu.um.programacion2.turnosapp.reservation.network.model.Availability
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityCategory
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityDay
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityProfessional
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Appointment
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessProfessional
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Slot
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * La respuesta real de `GET /api/professionals/202/availability?from=2026-12-07&to=2026-12-13`, medida con `curl -i`
 * contra el turnos local el 2026-12-07 (issue #9). Sin cambios: así responde turnos.
 */
const val REAL_AVAILABILITY_BODY = """{"professional":{"id":202,"firstName":"Martin","lastName":"Rivas","category":{"id":101,"name":"Cardiologia","enabled":true}},"from":"2026-12-07","to":"2026-12-13","timeZone":"America/Argentina/Mendoza","days":[{"date":"2026-12-07","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-08","status":"AVAILABLE","slots":[{"startTime":"11:30:00","endTime":"12:00:00"},{"startTime":"12:00:00","endTime":"12:30:00"},{"startTime":"12:30:00","endTime":"13:00:00"},{"startTime":"13:00:00","endTime":"13:30:00"},{"startTime":"13:30:00","endTime":"14:00:00"},{"startTime":"14:00:00","endTime":"14:30:00"}]},{"date":"2026-12-09","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-10","status":"AVAILABLE","slots":[{"startTime":"18:30:00","endTime":"19:00:00"},{"startTime":"19:30:00","endTime":"20:00:00"},{"startTime":"20:00:00","endTime":"20:30:00"},{"startTime":"20:30:00","endTime":"21:00:00"}]},{"date":"2026-12-11","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-12","status":"NO_SCHEDULE","slots":[]},{"date":"2026-12-13","status":"NO_SCHEDULE","slots":[]}]}"""

/**
 * Un proceso real de `GET /api/reservation-processes/{id}`, medido con `curl -i` contra el turnos local el 2026-12-07
 * (issue #9): un proceso `EXPIRED` del profesional 202. El `202` y el `200` de reservar devuelven el mismo formato.
 */
const val REAL_PROCESS_BODY = """{"id":"456b65d7-1cd2-4656-88da-c82af6e05d9c","status":"EXPIRED","expiresAt":"2026-11-17T16:09:38.401490Z","appointment":{"professionalId":202,"date":"2027-01-12","startTime":"11:30:00","endTime":"12:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"closing":{"reason":"FAILED_IN_CATEDRA"}}"""

/**
 * Un `409 RESERVATION_IN_PROGRESS` real de `POST /api/reservation-processes`, medido con `curl -i` contra el turnos
 * local el 2026-12-08 (issue #9): otro turno del 202 con el proceso `f5016787-...` en curso. Trae el `processId` de
 * ese proceso.
 */
const val REAL_RESERVATION_IN_PROGRESS_BODY = """{"detail":"Ya tenés una reserva en curso","instance":"/api/reservation-processes","status":409,"title":"Conflict","type":"https://www.jhipster.tech/problem/problem-with-message","code":"RESERVATION_IN_PROGRESS","processId":"f5016787-92d1-4e59-bd15-aa865d2014c0","message":"error.http.409","path":"/api/reservation-processes"}"""

/**
 * Un `409 RESERVATION_PROCESS_CLOSED` real de `POST .../phone`, medido con `curl` en el issue #9 sobre un proceso ya
 * vencido: el estado del proceso viene en `processStatus` y `status` es el número HTTP.
 */
const val REAL_PROCESS_CLOSED_BODY = """{"detail":"El proceso de reserva ya terminó","instance":"/api/reservation-processes/456b65d7-1cd2-4656-88da-c82af6e05d9c/phone","status":409,"title":"Conflict","type":"https://www.jhipster.tech/problem/problem-with-message","code":"RESERVATION_PROCESS_CLOSED","processStatus":"EXPIRED","message":"error.http.409","path":"/api/reservation-processes/456b65d7-1cd2-4656-88da-c82af6e05d9c/phone"}"""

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

/** Un proceso del 202 para el 19/1/2027 a las 11:30, en [status], con lo que se le pase. */
fun reservationProcess(
    id: String = "process-1",
    status: ProcessStatus = ProcessStatus.WAITING_FOR_PHONE_REQUEST,
    expiresAt: Instant? = null,
) = ReservationProcess(
    id = id,
    status = status,
    expiresAt = expiresAt,
    appointment = Appointment(202, LocalDate(2027, 1, 19), LocalTime(11, 30), LocalTime(12, 0)),
    professional = ProcessProfessional("Martin", "Rivas", "Cardiologia", 30),
)
