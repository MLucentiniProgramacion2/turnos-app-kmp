package ar.edu.um.programacion2.turnosapp.auth.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class LoginErrorTest {

    private fun http(status: Int, code: String? = null) = ApiError.Http(
        Service.TURNOS,
        status,
        if (code == null) null else JsonObject(mapOf("code" to JsonPrimitive(code))),
        retryAfterSeconds = null,
    )

    @Test
    fun eachLoginErrorHasItsMessageAndSaysIfTheRetryHintGoes() {
        val cases = listOf(
            http(401) to LoginError("Usuario o contraseña incorrectos", showRetryHint = false),
            http(400, "VALIDATION_ERROR") to LoginError("Usuario o contraseña incorrectos", showRetryHint = false),
            http(400) to LoginError("No se pudo completar la operación en el servicio de turnos", showRetryHint = true),
            http(500, "INTERNAL_ERROR") to LoginError("El servicio de turnos tuvo un error. Probá de nuevo", showRetryHint = true),
            ApiError.CouldNotConnect(Service.TURNOS) to
                LoginError("No se pudo conectar con el servicio de turnos", showRetryHint = true),
            ApiError.NoResponse(Service.TURNOS) to LoginError("El servicio de turnos no respondió", showRetryHint = true),
            ApiError.Unreadable(Service.TURNOS) to
                LoginError("El servicio de turnos respondió algo inesperado", showRetryHint = true),
        )
        for ((error, expected) in cases) {
            assertEquals(expected, loginError(error), error.toString())
        }
    }
}
