@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Cancellation
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Closing
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Confirmation
import ar.edu.um.programacion2.turnosapp.reservation.network.model.PhoneRejection
import ar.edu.um.programacion2.turnosapp.reservation.network.model.PhoneRequest
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class ProcessMessagesTest {

    @Test
    fun everyStatusHasItsText() {
        val cases = listOf(
            ProcessStatus.CREATING_HOLD to "Reservando el turno...",
            ProcessStatus.HOLD_CREATED to "Reservando el turno...",
            ProcessStatus.WAITING_FOR_PHONE_REQUEST to "Reservando el turno...",
            ProcessStatus.PHONE_REQUESTED to "Ingresá un teléfono para continuar",
            ProcessStatus.PHONE_SUBMITTED to "Teléfono enviado. Esperando la confirmación...",
            ProcessStatus.PHONE_REJECTED to "El teléfono fue rechazado",
            ProcessStatus.UNKNOWN to "Procesando...",
            ProcessStatus.CONFIRMED to "Turno confirmado",
            ProcessStatus.CANCELLED to "Reserva cancelada",
            ProcessStatus.EXPIRED to "La reserva venció sin completarse",
            ProcessStatus.INVALID to "La cátedra anuló la reserva",
            ProcessStatus.FAILED to "No se pudo reservar el turno",
        )
        assertEquals(ProcessStatus.entries.toSet(), cases.map { it.first }.toSet())
        for ((status, text) in cases) {
            assertEquals(text, processStatusText(reservationProcess(status = status)), "$status")
        }
    }

    @Test
    fun theMessagesOfTheCatedraAreShownAsTheyComeAndBlankOnesFallBackToOurs() {
        val requested = reservationProcess(status = ProcessStatus.PHONE_REQUESTED)
        assertEquals(
            "Ingrese un numero de telefono para continuar.",
            processStatusText(requested.copy(phoneRequest = PhoneRequest("Ingrese un numero de telefono para continuar."))),
        )
        assertEquals("Ingresá un teléfono para continuar", processStatusText(requested.copy(phoneRequest = PhoneRequest(" "))))

        val rejected = reservationProcess(status = ProcessStatus.PHONE_REJECTED)
        assertEquals(
            "El telefono ingresado no es valido.",
            processStatusText(rejected.copy(rejection = PhoneRejection("INVALID_PHONE_NUMBER", "El telefono ingresado no es valido."))),
        )
        assertEquals("El teléfono fue rechazado", processStatusText(rejected.copy(rejection = PhoneRejection("X", null))))
    }

    @Test
    fun everyClosingReasonOfTheTable() {
        val cases = listOf(
            "HOLD_OUTCOME_UNKNOWN" to "El horario puede quedar bloqueado unos minutos",
            "SLOT_ALREADY_HELD" to "Otra persona tomó ese turno",
            "SLOT_ALREADY_RESERVED" to "Otra persona tomó ese turno",
            "INVALID_SLOT" to "El turno o el profesional ya no están habilitados",
            "PROFESSIONAL_DISABLED" to "El turno o el profesional ya no están habilitados",
            "PROFESSIONAL_NOT_FOUND" to "El turno o el profesional ya no están habilitados",
            // Los de EXPIRED e INVALID, los propios de turnos y uno nuevo: nada, queda el mensaje del estado.
            "HOLD_EXPIRED" to null,
            "FAILED_IN_CATEDRA" to null,
            "NOT_FOUND_AFTER_EXPIRY" to null,
            "PHONE_PENDING_TIMEOUT" to null,
            "UNSPECIFIED" to null,
            "HOLD_NOT_SENT" to null,
            "CATEDRA_INVALID_RESPONSE" to null,
            "SOMETHING_NEW" to null,
            null to null,
        )
        for ((reason, text) in cases) assertEquals(text, closingReasonText(reason), "$reason")
    }

    @Test
    fun theDetailsHaveTheDatesInMendozaTheReasonAndTheClosingText() {
        // 03:45Z es 00:45 en Mendoza.
        val confirmed = reservationProcess(status = ProcessStatus.CONFIRMED)
            .copy(confirmation = Confirmation(Instant.parse("2026-12-08T03:45:10.123456Z")))
        assertEquals(listOf("Confirmado el 8/12/2026 a las 00:45"), processDetails(confirmed))

        val cancelled = reservationProcess(status = ProcessStatus.CANCELLED)
            .copy(cancellation = Cancellation("Me surgió un viaje", Instant.parse("2026-12-09T13:05:00Z")))
        assertEquals(listOf("Motivo: Me surgió un viaje", "Cancelada el 9/12/2026 a las 10:05"), processDetails(cancelled))
        assertEquals(emptyList(), processDetails(cancelled.copy(cancellation = Cancellation(null, null))))

        val failed = reservationProcess(status = ProcessStatus.FAILED).copy(closing = Closing("SLOT_ALREADY_HELD"))
        assertEquals(listOf("Otra persona tomó ese turno"), processDetails(failed))
        val expired = reservationProcess(status = ProcessStatus.EXPIRED).copy(closing = Closing("HOLD_EXPIRED"))
        assertEquals(emptyList(), processDetails(expired))
    }

    @Test
    fun theCancellationReasonNeverGoesToToString() {
        val cancellation = Cancellation("Me surgió un viaje", null)
        assertFalse("viaje" in cancellation.toString())
        assertFalse("viaje" in reservationProcess(status = ProcessStatus.CANCELLED).copy(cancellation = cancellation).toString())
        assertFalse("viaje" in ReservationProcessUiState(process = reservationProcess().copy(cancellation = cancellation)).toString())
    }

    /** 3a (DPA-04): "no llegó o no respondió" contra "turnos respondió con un error". */
    @Test
    fun aPollErrorSaysWhetherTurnosAnswered() {
        val cases = listOf(
            ApiError.CouldNotConnect(Service.TURNOS) to "Sin conexión con el servicio de turnos, reintentando...",
            ApiError.NoResponse(Service.TURNOS) to "Sin conexión con el servicio de turnos, reintentando...",
            ApiError.Http(Service.TURNOS, 503, null, null) to "El servicio de turnos respondió con un error, reintentando...",
            ApiError.Http(Service.TURNOS, 500, null, null) to "El servicio de turnos respondió con un error, reintentando...",
            ApiError.Http(Service.TURNOS, 403, null, null) to "El servicio de turnos respondió con un error, reintentando...",
            ApiError.Unreadable(Service.TURNOS) to "El servicio de turnos respondió con un error, reintentando...",
        )
        for ((error, text) in cases) {
            assertEquals(text, pollProblemText(pollProblemOf(error)), "$error")
        }
    }
}
