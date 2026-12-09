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

/**
 * La página real de `GET /api/reservation-processes?page=0&size=20` de un usuario común, medida con `curl -i` contra
 * el turnos local el 2026-12-08 (issue #11): seis procesos del 202, el `CONFIRMED` primero (el turno más nuevo) y
 * cinco `EXPIRED`. Con el `CONFIRMED`, turnos le preguntó a la cátedra (`catedraUpToDate: true`). Instantes con 6
 * decimales.
 */
const val REAL_MY_RESERVATIONS_BODY = """{"page":0,"size":20,"totalElements":6,"totalPages":1,"catedraUpToDate":true,"processes":[{"id":"50b20ddf-1eb2-4864-b20e-40a0560600d7","status":"CONFIRMED","expiresAt":"2026-12-08T05:35:53.804326Z","appointment":{"professionalId":202,"date":"2027-01-26","startTime":"11:30:00","endTime":"12:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"confirmation":{"confirmedAt":"2026-12-08T05:26:46.912629Z"}},{"id":"f5016787-92d1-4e59-bd15-aa865d2014c0","status":"EXPIRED","expiresAt":"2026-12-08T03:50:59.656748Z","appointment":{"professionalId":202,"date":"2027-01-21","startTime":"18:00:00","endTime":"18:30:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"closing":{"reason":"HOLD_EXPIRED"}},{"id":"9bb8ae92-2ca0-4e78-83f6-ddfd8554c6c6","status":"EXPIRED","expiresAt":"2026-12-08T04:45:18.987274Z","appointment":{"professionalId":202,"date":"2027-01-19","startTime":"14:00:00","endTime":"14:30:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"closing":{"reason":"HOLD_EXPIRED"}},{"id":"d85a09f6-0c4b-4adb-b858-6f0fe2ecbb60","status":"EXPIRED","expiresAt":"2026-12-08T04:20:06.575894Z","appointment":{"professionalId":202,"date":"2027-01-19","startTime":"12:30:00","endTime":"13:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"closing":{"reason":"HOLD_EXPIRED"}},{"id":"1a340fad-a6e9-4055-b1a1-ae3787a481f4","status":"EXPIRED","expiresAt":"2026-12-08T03:40:14.878006Z","appointment":{"professionalId":202,"date":"2027-01-19","startTime":"11:30:00","endTime":"12:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"closing":{"reason":"HOLD_EXPIRED"}},{"id":"456b65d7-1cd2-4656-88da-c82af6e05d9c","status":"EXPIRED","expiresAt":"2026-11-17T16:09:38.401490Z","appointment":{"professionalId":202,"date":"2027-01-12","startTime":"11:30:00","endTime":"12:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"closing":{"reason":"FAILED_IN_CATEDRA"}}]}"""

/** La misma lista con `size=2` (issue #11): tres páginas. */
const val REAL_MY_RESERVATIONS_SMALL_PAGE_BODY = """{"page":0,"size":2,"totalElements":6,"totalPages":3,"catedraUpToDate":true,"processes":[{"id":"50b20ddf-1eb2-4864-b20e-40a0560600d7","status":"CONFIRMED","expiresAt":"2026-12-08T05:35:53.804326Z","appointment":{"professionalId":202,"date":"2027-01-26","startTime":"11:30:00","endTime":"12:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"confirmation":{"confirmedAt":"2026-12-08T05:26:46.912629Z"}},{"id":"f5016787-92d1-4e59-bd15-aa865d2014c0","status":"EXPIRED","expiresAt":"2026-12-08T03:50:59.656748Z","appointment":{"professionalId":202,"date":"2027-01-21","startTime":"18:00:00","endTime":"18:30:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"closing":{"reason":"HOLD_EXPIRED"}}]}"""

/** Una página fuera de rango (`page=5&size=20`, issue #11): vacía, con los totales. */
const val REAL_MY_RESERVATIONS_OUT_OF_RANGE_BODY = """{"page":5,"size":20,"totalElements":6,"totalPages":1,"catedraUpToDate":true,"processes":[]}"""

/** El `400` real de `?status=NO_EXISTE` (issue #11): `VALIDATION_ERROR` con el `fieldError` de `status`. */
const val REAL_MY_RESERVATIONS_INVALID_STATUS_BODY = """{"detail":"Invalid request parameters","instance":"/api/reservation-processes","status":400,"title":"Method argument not valid","type":"https://www.jhipster.tech/problem/constraint-violation","message":"error.validation","path":"/api/reservation-processes","fieldErrors":[{"field":"status","message":"Failed to convert value","objectName":"myReservationsParams"}],"code":"VALIDATION_ERROR"}"""

/**
 * El `409 RESERVATION_NOT_CANCELLABLE` real de `POST .../cancel` sobre un proceso `EXPIRED`, sin cuerpo ni
 * `Content-Type` (issue #11): `processStatus` trae el estado local; el `status` del cuerpo es el número HTTP.
 */
const val REAL_CANCEL_NOT_CANCELLABLE_BODY = """{"detail":"Solo se pueden cancelar reservas confirmadas","instance":"/api/reservation-processes/1a340fad-a6e9-4055-b1a1-ae3787a481f4/cancel","status":409,"title":"Conflict","type":"https://www.jhipster.tech/problem/problem-with-message","code":"RESERVATION_NOT_CANCELLABLE","processStatus":"EXPIRED","message":"error.http.409","path":"/api/reservation-processes/1a340fad-a6e9-4055-b1a1-ae3787a481f4/cancel"}"""

/**
 * El proceso 5 real después de cancelarlo con la app (`GET /api/reservation-processes/{id}`, issue #11): `CANCELLED`,
 * con `confirmation` y `cancellation.cancelledAt`. El motivo real se reemplazó por "Motivo ficticio" (DPA-10).
 */
const val REAL_CANCELLED_PROCESS_BODY = """{"id":"50b20ddf-1eb2-4864-b20e-40a0560600d7","status":"CANCELLED","expiresAt":"2026-12-08T05:35:53.804326Z","appointment":{"professionalId":202,"date":"2027-01-26","startTime":"11:30:00","endTime":"12:00:00"},"professional":{"firstName":"Martin","lastName":"Rivas","categoryName":"Cardiologia","slotDurationMinutes":30},"phoneRequest":{"message":"Ingrese un numero de telefono para continuar."},"confirmation":{"confirmedAt":"2026-12-08T05:26:46.912629Z"},"cancellation":{"reason":"Motivo ficticio","cancelledAt":"2026-12-09T00:43:57.541234Z"}}"""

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
