package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

/** Todas las filas de la tabla de flujos alternativos de CU-08: status y `code` → mensaje y efecto. */
class PhoneMessagesTest {

    private fun http(status: Int, code: String?) =
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null)

    @Test
    fun everyRowOfTheTable() {
        val cases = listOf(
            http(400, "INVALID_PHONE_NUMBER") to PhoneFailure("El teléfono no es válido", PhoneFailureEffect.RESUME),
            http(400, "VALIDATION_ERROR") to PhoneFailure("El teléfono no es válido", PhoneFailureEffect.RESUME),
            http(409, "PHONE_NOT_REQUESTED") to PhoneFailure("Todavía no se pidió el teléfono", PhoneFailureEffect.RESUME),
            http(409, "PHONE_ALREADY_SUBMITTED") to
                PhoneFailure("El teléfono ya se envió. Esperando la confirmación...", PhoneFailureEffect.RESUME),
            http(409, "RESERVATION_PROCESS_CLOSED") to PhoneFailure(null, PhoneFailureEffect.REREAD),
            http(409, "RESERVATION_EXPIRED") to PhoneFailure(null, PhoneFailureEffect.DEADLINE_PASSED),
            http(404, "RESERVATION_PROCESS_NOT_FOUND") to PhoneFailure(null, PhoneFailureEffect.NOT_FOUND),
            http(503, "PHONE_SUBMISSION_UNCONFIRMED") to
                PhoneFailure("No se pudo confirmar el envío. Escribilo de nuevo para reenviarlo", PhoneFailureEffect.RESUME),
            ApiError.NoResponse(Service.TURNOS) to
                PhoneFailure("No sabemos si llegó. Escribilo de nuevo para reenviarlo", PhoneFailureEffect.RESUME),
            ApiError.Unreadable(Service.TURNOS) to
                PhoneFailure("No sabemos si llegó. Escribilo de nuevo para reenviarlo", PhoneFailureEffect.RESUME),
            ApiError.CouldNotConnect(Service.TURNOS) to PhoneFailure(
                "No se pudo conectar con el servicio de turnos. El teléfono no se envió. Escribilo de nuevo",
                PhoneFailureEffect.RESUME,
            ),
            http(500, "INTERNAL_ERROR") to PhoneFailure(
                "El teléfono se envió, pero hubo un error al registrarlo. Esperá el resultado",
                PhoneFailureEffect.RESUME,
            ),
            http(401, null) to PhoneFailure(null, PhoneFailureEffect.SESSION_ENDED),
        )
        for ((error, expected) in cases) {
            assertEquals(expected, phoneSubmitFailure(error), "$error")
        }
    }

    /** Lo que la tabla no nombra: el mensaje común según el status (DPA-04), y se sigue consultando. */
    @Test
    fun anythingElseGetsTheCommonMessage() {
        val cases = listOf(
            http(400, null) to "No se pudo completar la operación en el servicio de turnos", // {id} que no es un UUID
            http(403, null) to "No tenés permiso para esta operación",
            http(404, null) to "No se pudo completar la operación en el servicio de turnos", // 404 sin el code
            http(409, "SOMETHING_NEW") to "No se pudo completar la operación en el servicio de turnos",
            http(500, null) to "El servicio de turnos tuvo un error. Probá de nuevo", // 500 sin INTERNAL_ERROR
            http(502, "UPSTREAM_INVALID_RESPONSE") to "Un servicio respondió de una forma inesperada. Probá de nuevo",
            http(503, null) to "El servicio de turnos tuvo un error. Probá de nuevo",
        )
        for ((error, message) in cases) {
            assertEquals(PhoneFailure(message, PhoneFailureEffect.RESUME), phoneSubmitFailure(error), "$error")
        }
    }
}
