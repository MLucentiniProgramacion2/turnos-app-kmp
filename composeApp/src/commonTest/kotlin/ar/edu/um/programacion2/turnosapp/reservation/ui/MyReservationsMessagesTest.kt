@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.ExperimentalTime

class MyReservationsMessagesTest {

    @Test
    fun theGroupsSendTheStatusesOfTheUseCase() {
        assertEquals(emptyList(), ReservationFilter.ALL.statuses)
        assertEquals(
            listOf(
                "CREATING_HOLD",
                "HOLD_CREATED",
                "WAITING_FOR_PHONE_REQUEST",
                "PHONE_REQUESTED",
                "PHONE_SUBMITTED",
                "PHONE_REJECTED",
            ),
            ReservationFilter.IN_PROGRESS.statuses.map { it.name },
        )
        assertEquals(listOf("CONFIRMED"), ReservationFilter.CONFIRMED.statuses.map { it.name })
        assertEquals(listOf("CANCELLED", "EXPIRED", "INVALID", "FAILED"), ReservationFilter.FINISHED.statuses.map { it.name })
        assertEquals(listOf("Todas", "En curso", "Confirmadas", "Terminadas"), ReservationFilter.entries.map { it.label })
    }

    @Test
    fun everyKnownStatusIsInExactlyOneGroup() {
        val grouped = ReservationFilter.entries.flatMap { it.statuses }
        assertEquals(grouped.size, grouped.toSet().size)
        assertEquals(ProcessStatus.entries.toSet() - ProcessStatus.UNKNOWN, grouped.toSet())
    }

    @Test
    fun everyStatusHasItsTextAndTheInProgressMark() {
        val expected = mapOf(
            ProcessStatus.CREATING_HOLD to ("Reservando el turno" to true),
            ProcessStatus.HOLD_CREATED to ("Reservando el turno" to true),
            ProcessStatus.WAITING_FOR_PHONE_REQUEST to ("Reservando el turno" to true),
            ProcessStatus.PHONE_REQUESTED to ("Esperando tu teléfono" to true),
            ProcessStatus.PHONE_SUBMITTED to ("Teléfono enviado" to true),
            ProcessStatus.PHONE_REJECTED to ("Teléfono rechazado" to true),
            ProcessStatus.CONFIRMED to ("Confirmada" to false),
            ProcessStatus.CANCELLED to ("Cancelada" to false),
            ProcessStatus.EXPIRED to ("Vencida" to false),
            ProcessStatus.INVALID to ("Anulada por la cátedra" to false),
            ProcessStatus.FAILED to ("No se pudo reservar" to false),
            // 3d: un estado que la app no conoce se trata como intermedio (DPA-04).
            ProcessStatus.UNKNOWN to ("Estado desconocido" to true),
        )
        assertEquals(ProcessStatus.entries.toSet(), expected.keys)
        for ((status, pair) in expected) {
            assertEquals(pair.first, reservationStatusLabel(status), status.name)
            assertEquals(pair.second, isInProgress(status), status.name)
        }
    }

    @Test
    fun appendPageKeepsTheBackendOrderAndDiscardsRepeatedIds() {
        val current = listOf(reservationProcess(id = "a"), reservationProcess(id = "b"))
        val received = listOf(reservationProcess(id = "b"), reservationProcess(id = "c"), reservationProcess(id = "d"))

        assertEquals(listOf("a", "b", "c", "d"), appendPage(current, received).map { it.id })
    }

    @Test
    fun appendPageAlsoDiscardsAnIdRepeatedInsideThePageAndKeepsTheFirst() {
        val received = listOf(
            reservationProcess(id = "a", status = ProcessStatus.CONFIRMED),
            reservationProcess(id = "a", status = ProcessStatus.CANCELLED),
            reservationProcess(id = "b"),
        )

        val result = appendPage(emptyList(), received)

        assertEquals(listOf("a", "b"), result.map { it.id })
        assertEquals(ProcessStatus.CONFIRMED, result.first().status)
    }

    @Test
    fun appendPageWithAnEmptyPageLeavesTheList() {
        val current = listOf(reservationProcess(id = "a"))
        assertEquals(current, appendPage(current, emptyList()))
    }

    @Test
    fun theAppointmentGoesWithTheWeekdayTheYearAndTheHour() {
        // reservationProcess: martes 19/1/2027 a las 11:30.
        assertEquals("Mar 19/1/2027 a las 11:30", appointmentText(reservationProcess()))
    }

    @Test
    fun theErrorsOfTheList() {
        val cases = listOf(
            http(400, "VALIDATION_ERROR") to "No se pudo cargar la lista",
            ApiError.CouldNotConnect(Service.TURNOS) to "No se pudo conectar con el servicio de turnos",
            ApiError.NoResponse(Service.TURNOS) to "El servicio de turnos no respondió",
            http(500, "INTERNAL_ERROR") to "El servicio de turnos tuvo un error. Probá de nuevo",
            http(403, null) to "No tenés permiso para esta operación",
        )
        for ((error, message) in cases) assertEquals(message, myReservationsErrorMessage(error), error.toString())
        // Un 400 sin VALIDATION_ERROR: el mensaje común.
        assertEquals(commonErrorMessage(http(400, null)), myReservationsErrorMessage(http(400, null)))
        // El 401 no tiene mensaje propio: App vuelve al login.
        assertNull(myReservationsErrorMessage(http(401, null)))
    }

    @Test
    fun theEmptyListSaysWhetherThereIsAFilter() {
        assertEquals("Todavía no tenés reservas", emptyListText(ReservationFilter.ALL))
        for (filter in ReservationFilter.entries - ReservationFilter.ALL) {
            assertEquals("No tenés reservas en este grupo", emptyListText(filter))
        }
    }

    private fun http(status: Int, code: String?) =
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null)
}
