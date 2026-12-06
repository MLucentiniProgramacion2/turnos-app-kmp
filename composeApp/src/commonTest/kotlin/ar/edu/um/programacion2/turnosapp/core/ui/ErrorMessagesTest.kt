package ar.edu.um.programacion2.turnosapp.core.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorMessagesTest {

    private fun http(service: Service, status: Int, code: String? = null, retryAfter: Long? = null, detail: String? = null) =
        ApiError.Http(
            service = service,
            status = status,
            body = JsonObject(
                buildMap {
                    if (code != null) put("code", JsonPrimitive(code))
                    if (detail != null) put("detail", JsonPrimitive(detail))
                },
            ),
            retryAfterSeconds = retryAfter,
        )

    @Test
    fun eachErrorHasItsCommonMessageAndSaysWhichServiceFailed() {
        val cases = listOf(
            ApiError.CouldNotConnect(Service.TURNOS) to "No se pudo conectar con el servicio de turnos",
            ApiError.CouldNotConnect(Service.CATALOGO) to "No se pudo conectar con el servicio de catálogo",
            ApiError.NoResponse(Service.TURNOS) to "El servicio de turnos no respondió",
            ApiError.NoResponse(Service.CATALOGO) to "El servicio de catálogo no respondió",
            ApiError.Unreadable(Service.TURNOS) to "El servicio de turnos respondió algo inesperado",
            http(Service.TURNOS, 401) to "Tu sesión venció. Iniciá sesión de nuevo",
            http(Service.CATALOGO, 403) to "No tenés permiso para esta operación",
            http(Service.CATALOGO, 503, "CATALOG_NOT_INITIALIZED") to
                "El catálogo todavía no está disponible. Probá en un rato",
            http(Service.CATALOGO, 503, "CATALOG_NOT_INITIALIZED", retryAfter = 30) to
                "El catálogo todavía no está disponible. Probá en 30 segundos",
            http(Service.CATALOGO, 503, "CATALOG_NOT_INITIALIZED", retryAfter = 1) to
                "El catálogo todavía no está disponible. Probá en 1 segundo",
            http(Service.TURNOS, 503, "CATALOG_UNAVAILABLE", retryAfter = 10) to
                "No se pudo consultar el catálogo de profesionales. Probá en 10 segundos",
            http(Service.TURNOS, 503, "CATALOG_UNAVAILABLE") to
                "No se pudo consultar el catálogo de profesionales. Probá en un rato",
            http(Service.TURNOS, 503, "CATEDRA_UNAVAILABLE") to
                "El sistema de turnos de la cátedra no responde. Probá en un rato",
            http(Service.TURNOS, 502, "UPSTREAM_INVALID_RESPONSE") to
                "Un servicio respondió de una forma inesperada. Probá de nuevo",
            http(Service.TURNOS, 500, "INTERNAL_ERROR") to "El servicio de turnos tuvo un error. Probá de nuevo",
            http(Service.CATALOGO, 503) to "El servicio de catálogo tuvo un error. Probá de nuevo",
            http(Service.TURNOS, 409, "UN_CODE_NUEVO") to "No se pudo completar la operación en el servicio de turnos",
            http(Service.CATALOGO, 400) to "No se pudo completar la operación en el servicio de catálogo",
        )
        for ((error, expected) in cases) {
            assertEquals(expected, commonErrorMessage(error), error.toString())
        }
    }

    @Test
    fun theDetailIsNeverShown() {
        val error = http(Service.TURNOS, 409, "UN_CODE_NUEVO", detail = "Slot already held")

        assertEquals("No se pudo completar la operación en el servicio de turnos", commonErrorMessage(error))
    }
}
