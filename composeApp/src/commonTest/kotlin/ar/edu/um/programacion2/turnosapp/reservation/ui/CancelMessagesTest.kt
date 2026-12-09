@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.ExperimentalTime

class CancelMessagesTest {

    private fun http(status: Int, code: String?) =
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null)

    @Test
    fun theTableOfTheUseCase() {
        val stay = CancelFailureEffect.STAY_IN_DIALOG
        val reread = CancelFailureEffect.REREAD
        val cases = listOf(
            // No se canceló: no llegó a la cátedra (o a turnos).
            http(503, "CATEDRA_UNAVAILABLE") to
                CancelFailure("La cátedra no responde. La reserva no se canceló", stay),
            ApiError.CouldNotConnect(Service.TURNOS) to
                CancelFailure("No se pudo conectar con el servicio de turnos. La reserva no se canceló", stay),
            http(400, "VALIDATION_ERROR") to CancelFailure("El motivo puede tener hasta 500 caracteres", stay),
            // Puede que se haya cancelado.
            http(503, "CANCELLATION_OUTCOME_UNKNOWN") to
                CancelFailure("La cátedra no respondió. Puede que se haya cancelado", stay, uncertain = true),
            ApiError.NoResponse(Service.TURNOS) to
                CancelFailure("El servicio de turnos no respondió. Puede que se haya cancelado", stay, uncertain = true),
            ApiError.Unreadable(Service.TURNOS) to CancelFailure(
                "El servicio de turnos respondió algo inesperado. Puede que se haya cancelado",
                stay,
                uncertain = true,
            ),
            // Cierran el diálogo y releen.
            http(409, "RESERVATION_NOT_CANCELLABLE") to CancelFailure(NOT_CANCELLABLE_TEXT, reread, notCancellable = true),
            http(500, "INTERNAL_ERROR") to CancelFailure(UNCONFIRMED, reread, uncertain = true),
            http(502, "UPSTREAM_INVALID_RESPONSE") to CancelFailure(UNCONFIRMED, reread, uncertain = true),
            // Lo que la tabla no conoce: la app no afirma que no se canceló.
            http(503, "SOMETHING_NEW") to CancelFailure(UNCONFIRMED, reread, uncertain = true),
            http(400, null) to CancelFailure(UNCONFIRMED, reread, uncertain = true),
            http(403, null) to CancelFailure(UNCONFIRMED, reread, uncertain = true),
            // Cortan.
            http(404, "RESERVATION_PROCESS_NOT_FOUND") to CancelFailure(null, CancelFailureEffect.NOT_FOUND),
            http(401, null) to CancelFailure(null, CancelFailureEffect.SESSION_ENDED),
        )
        for ((error, expected) in cases) assertEquals(expected, cancelFailure(error), error.toString())
    }

    @Test
    fun theQuestionNamesTheAppointmentAndTheProfessional() {
        // reservationProcess: martes 19/1/2027 a las 11:30 con Martin Rivas.
        assertEquals("¿Cancelar el turno del Mar 19/1/2027 a las 11:30 con Martin Rivas?", cancelQuestion(reservationProcess()))
    }

    private companion object {
        const val UNCONFIRMED = "No se pudo confirmar la cancelación. Revisá Mis reservas en unos minutos"
    }
}
