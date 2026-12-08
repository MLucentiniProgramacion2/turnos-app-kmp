package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.reservation.ui.ConfirmAction.Back
import ar.edu.um.programacion2.turnosapp.reservation.ui.ConfirmAction.BackToSearch
import ar.edu.um.programacion2.turnosapp.reservation.ui.ConfirmAction.ChooseAnother
import ar.edu.um.programacion2.turnosapp.reservation.ui.ConfirmAction.MyReservations
import ar.edu.um.programacion2.turnosapp.reservation.ui.ConfirmAction.Retry
import ar.edu.um.programacion2.turnosapp.reservation.ui.ConfirmAction.ViewProcess
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class ConfirmReservationMessagesTest {

    private fun http(status: Int, code: String?, retryAfter: Long? = null, processId: String? = null) = ApiError.Http(
        service = Service.TURNOS,
        status = status,
        body = buildJsonObject {
            put("status", JsonPrimitive(status))
            if (code != null) put("code", JsonPrimitive(code))
            // El detail nunca decide ni se muestra: va uno engañoso para comprobarlo.
            put("detail", JsonPrimitive("El horario puede quedar bloqueado"))
            if (processId != null) put("processId", JsonPrimitive(processId))
        },
        retryAfterSeconds = retryAfter,
    )

    /** Todas las filas de la tabla de CU-06, con sus flujos 4c a 4f, el 401 y los code que la tabla no nombra. */
    @Test
    fun everyRowOfTheCu06Table() {
        val cases: List<Pair<ApiError, ConfirmFailure>> = listOf(
            http(409, "RESERVATION_IN_PROGRESS", processId = "p-2") to ConfirmFailure(
                "Ya tenés una reserva en curso para otro turno. Terminala o esperá a que venza", listOf(ViewProcess("p-2")),
            ),
            http(409, "RESERVATION_IN_PROGRESS") to ConfirmFailure(
                "Ya tenés una reserva en curso para otro turno. Terminala o esperá a que venza", listOf(MyReservations),
            ),
            http(409, "SLOT_NOT_AVAILABLE") to ConfirmFailure("Otra persona tomó ese turno", listOf(ChooseAnother)),
            http(409, "RESERVATION_EXPIRED") to ConfirmFailure("El turno se liberó antes de confirmarse", listOf(ChooseAnother)),
            http(400, "INVALID_SLOT") to ConfirmFailure(
                "Ese turno ya no es válido: pudo haber empezado o cambiado la agenda", listOf(ChooseAnother),
            ),
            http(400, "INVALID_DATE_RANGE") to ConfirmFailure("Esa fecha ya no se puede reservar", listOf(ChooseAnother)),
            http(400, "PROFESSIONAL_DISABLED") to ConfirmFailure("Este profesional ya no está atendiendo", listOf(BackToSearch)),
            http(404, "PROFESSIONAL_NOT_FOUND") to ConfirmFailure("El profesional ya no existe", listOf(BackToSearch)),
            http(409, "PROFILE_INCOMPLETE") to ConfirmFailure("Tu nombre o apellido no sirven para reservar", listOf(Back)),
            http(400, "VALIDATION_ERROR") to ConfirmFailure("No se pudo armar la reserva", listOf(Back)),
            http(503, "CATALOG_UNAVAILABLE") to ConfirmFailure(
                "No se pudo consultar el catálogo de profesionales. No se reservó. Probá en un rato", listOf(Retry),
            ),
            http(503, "CATALOG_UNAVAILABLE", retryAfter = 30) to ConfirmFailure(
                "No se pudo consultar el catálogo de profesionales. No se reservó. Probá en 30 segundos", listOf(Retry),
            ),
            http(503, "CATEDRA_UNAVAILABLE") to ConfirmFailure(
                "El sistema de turnos de la cátedra no responde. No se reservó", listOf(Retry),
            ),
            http(502, "UPSTREAM_INVALID_RESPONSE") to ConfirmFailure(
                "Un servicio respondió de una forma inesperada. No se reservó", listOf(Retry),
            ),
            // 4c
            http(503, "HOLD_OUTCOME_UNKNOWN") to ConfirmFailure(
                "La cátedra no respondió. El horario puede quedar bloqueado unos minutos: te conviene elegir otro",
                listOf(ChooseAnother),
            ),
            // 4e, con y sin code
            http(500, "INTERNAL_ERROR") to ConfirmFailure(
                "Hubo un error al reservar. El horario puede quedar bloqueado unos minutos. Revisá Mis reservas",
                listOf(MyReservations),
            ),
            http(500, null) to ConfirmFailure(
                "Hubo un error al reservar. El horario puede quedar bloqueado unos minutos. Revisá Mis reservas",
                listOf(MyReservations),
            ),
            // 4d (DPA-07) y un 2xx que no se puede leer
            ApiError.NoResponse(Service.TURNOS) to ConfirmFailure(
                "No sabemos si la reserva se inició", listOf(Retry, MyReservations),
            ),
            ApiError.Unreadable(Service.TURNOS) to ConfirmFailure(
                "No sabemos si la reserva se inició", listOf(Retry, MyReservations),
            ),
            // 4f
            ApiError.CouldNotConnect(Service.TURNOS) to ConfirmFailure(
                "No se pudo conectar con el servicio de turnos. No se reservó", listOf(Retry),
            ),
            // El 401 (USER_NOT_FOUND o sin cuerpo): sin mensaje propio, App vuelve al login.
            http(401, "USER_NOT_FOUND") to ConfirmFailure(null, emptyList()),
            ApiError.Http(Service.TURNOS, 401, body = null, retryAfterSeconds = null) to ConfirmFailure(null, emptyList()),
            // Un code que la tabla no nombra, o uno conocido con otro status: el mensaje genérico, y reintentar o revisar.
            http(409, "SOMETHING_NEW") to ConfirmFailure(
                "No se pudo completar la operación en el servicio de turnos", listOf(Retry, MyReservations),
            ),
            http(503, "SOMETHING_NEW") to ConfirmFailure(
                "El servicio de turnos tuvo un error. Probá de nuevo", listOf(Retry, MyReservations),
            ),
            http(400, "SLOT_NOT_AVAILABLE") to ConfirmFailure(
                "No se pudo completar la operación en el servicio de turnos", listOf(Retry, MyReservations),
            ),
        )
        for ((error, expected) in cases) {
            assertEquals(expected, confirmReservationFailure(error), "$error")
        }
    }

    @Test
    fun everyActionHasItsLabel() {
        val cases = listOf(
            Retry to "Reintentar",
            ChooseAnother to "Elegir otro",
            BackToSearch to "Volver a la búsqueda",
            ViewProcess("p-2") to "Ver la reserva en curso",
            MyReservations to "Ver mis reservas",
            Back to "Volver",
        )
        for ((action, label) in cases) {
            assertEquals(label, confirmActionLabel(action))
        }
    }
}
