package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class AvailabilityMessagesTest {

    @Test
    fun eachDayStatusHasItsTextAndOnlyAvailableHasNone() {
        val cases = mapOf(
            DayStatus.AVAILABLE to null,
            DayStatus.NO_SCHEDULE to "No atiende este día",
            DayStatus.DAY_OVER to "Ya no quedan turnos hoy",
            DayStatus.FULLY_BOOKED to "Sin turnos libres",
            DayStatus.UNKNOWN to "Sin turnos disponibles",
        )
        assertEquals(DayStatus.entries.toSet(), cases.keys)
        for ((status, text) in cases) assertEquals(text, dayStatusText(status), status.name)
    }

    @Test
    fun everyRowOfTheTableOfCu05HasItsMessageAndItsAction() {
        val retry = AvailabilityAction.RETRY
        val back = AvailabilityAction.BACK
        val cases: List<Pair<ApiError, AvailabilityFailure>> = listOf(
            http(400, "PROFESSIONAL_DISABLED") to AvailabilityFailure("Este profesional ya no está atendiendo", back),
            http(404, "PROFESSIONAL_NOT_FOUND") to AvailabilityFailure("El profesional ya no existe", back),
            http(400, "INVALID_DATE_RANGE") to AvailabilityFailure("Revisá la fecha y la hora del teléfono", retry),
            http(400, "VALIDATION_ERROR") to
                AvailabilityFailure("No se pudo completar la operación en el servicio de turnos", back),
            http(503, "CATALOG_UNAVAILABLE") to
                AvailabilityFailure("No se pudo consultar el catálogo de profesionales. Probá en un rato", retry),
            http(503, "CATALOG_UNAVAILABLE", retryAfter = 30) to
                AvailabilityFailure("No se pudo consultar el catálogo de profesionales. Probá en 30 segundos", retry),
            http(503, "CATEDRA_UNAVAILABLE") to
                AvailabilityFailure("El sistema de turnos de la cátedra no responde. Probá en un rato", retry),
            http(502, "UPSTREAM_INVALID_RESPONSE") to
                AvailabilityFailure("Un servicio respondió de una forma inesperada. Probá de nuevo", retry),
            http(500, "INTERNAL_ERROR") to AvailabilityFailure("El servicio de turnos tuvo un error. Probá de nuevo", retry),
            // El 401 no tiene mensaje propio: App vuelve al login (CU-03).
            http(401, null) to AvailabilityFailure(null, retry),
            ApiError.CouldNotConnect(Service.TURNOS) to
                AvailabilityFailure("No se pudo conectar con el servicio de turnos", retry),
            ApiError.NoResponse(Service.TURNOS) to AvailabilityFailure("El servicio de turnos no respondió", retry),
            ApiError.Unreadable(Service.TURNOS) to
                AvailabilityFailure("El servicio de turnos respondió algo inesperado", retry),
            // Un code que la tabla no nombra: mensaje genérico por status y "Reintentar" (es una consulta).
            http(409, "SOMETHING_NEW") to
                AvailabilityFailure("No se pudo completar la operación en el servicio de turnos", retry),
            http(503, "SOMETHING_NEW") to AvailabilityFailure("El servicio de turnos tuvo un error. Probá de nuevo", retry),
            // El mismo code con otro status no es esa fila: se decide por los dos.
            http(404, "PROFESSIONAL_DISABLED") to
                AvailabilityFailure("No se pudo completar la operación en el servicio de turnos", retry),
        )
        for ((error, expected) in cases) assertEquals(expected, availabilityFailure(error), error.toString())
    }

    private fun http(status: Int, code: String?, retryAfter: Long? = null) = ApiError.Http(
        service = Service.TURNOS,
        status = status,
        body = code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } },
        retryAfterSeconds = retryAfter,
    )
}
