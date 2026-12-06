package ar.edu.um.programacion2.turnosapp.auth.ui

import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.EMAIL
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.FIRST_NAME
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.IMAGE_URL
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.LAST_NAME
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.LOGIN
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.PASSWORD
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterMessages as M
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.AppJson
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class RegisterFailureTest {

    private fun http(status: Int, body: String?) = ApiError.Http(
        Service.TURNOS,
        status,
        body?.let { AppJson.parseToJsonElement(it).jsonObject },
        retryAfterSeconds = null,
    )

    /** Como los arma JHipster: `type` con la URL del problema y, en los tres errores del registro, sin `code`. */
    private fun jhipsterType(name: String) =
        http(400, """{"type":"https://www.jhipster.tech/problem/$name","title":"x","status":400,"detail":"x"}""")

    /** Un `VALIDATION_ERROR` con un `fieldError` por cada campo, con el `message` en inglés de la JVM. */
    private fun validationError(vararg fields: String) = http(
        400,
        """{"type":"https://www.jhipster.tech/problem/constraint-violation","status":400,"code":"VALIDATION_ERROR",
           "fieldErrors":[${fields.joinToString(",") { """{"objectName":"managedUserVM","field":"$it","message":"must not be blank"}""" }}]}""",
    )

    @Test
    fun eachRegisterErrorGoesToItsFieldOrToTheGeneralMessage() {
        val cases: List<Pair<ApiError, RegisterFailure>> = listOf(
            jhipsterType("login-already-used") to RegisterFailure(mapOf(LOGIN to M.LOGIN_TAKEN)),
            jhipsterType("email-already-used") to RegisterFailure(mapOf(EMAIL to M.EMAIL_TAKEN)),
            jhipsterType("invalid-password") to RegisterFailure(mapOf(PASSWORD to M.PASSWORD_LENGTH)),
            validationError("login") to RegisterFailure(mapOf(LOGIN to M.LOGIN_REJECTED)),
            validationError("password", "email") to
                RegisterFailure(mapOf(PASSWORD to M.PASSWORD_LENGTH, EMAIL to M.EMAIL_INVALID)),
            validationError("firstName", "lastName", "imageUrl") to RegisterFailure(
                mapOf(FIRST_NAME to M.FIRST_NAME_LENGTH, LAST_NAME to M.LAST_NAME_LENGTH, IMAGE_URL to M.IMAGE_URL_LENGTH),
            ),
            // un campo que la app no muestra, solo o con otros
            validationError("langKey") to RegisterFailure(message = M.CHECK_THE_DATA),
            validationError("login", "otroCampo") to
                RegisterFailure(mapOf(LOGIN to M.LOGIN_REJECTED), message = M.CHECK_THE_DATA),
            // sin fieldErrors: el cuerpo no era un JSON legible
            http(400, """{"status":400,"code":"VALIDATION_ERROR"}""") to RegisterFailure(message = M.CHECK_THE_DATA),
            // un 400 sin type conocido ni code: el mensaje común
            http(400, null) to RegisterFailure(
                message = "No se pudo completar la operación en el servicio de turnos",
                showRetryHint = true,
            ),
            http(500, """{"status":500,"code":"INTERNAL_ERROR"}""") to
                RegisterFailure(message = "El servicio de turnos tuvo un error. Probá de nuevo", showRetryHint = true),
            ApiError.CouldNotConnect(Service.TURNOS) to
                RegisterFailure(message = "No se pudo conectar con el servicio de turnos", showRetryHint = true),
            // 5a: el 201 se perdió; la cuenta puede haberse creado
            ApiError.NoResponse(Service.TURNOS) to
                RegisterFailure(message = "El servicio de turnos no respondió", showRetryHint = true),
        )
        for ((error, expected) in cases) {
            assertEquals(expected, registerFailure(error), error.toString())
        }
    }

    @Test
    fun theTypeIsReadOnlyFromItsEndAndOnlyIn400() {
        // el mismo type con otro status no es "ese usuario ya existe"
        val conflict = http(409, """{"type":"https://www.jhipster.tech/problem/login-already-used"}""")

        assertEquals(emptyMap(), registerFailure(conflict).fieldErrors)
    }

    @Test
    fun aFieldErrorWithoutFieldOrNotAStringIsUnknown() {
        val body: JsonObject = AppJson.parseToJsonElement(
            """{"code":"VALIDATION_ERROR","fieldErrors":[{"message":"x"},{"field":3},"texto"]}""",
        ).jsonObject

        assertEquals(
            RegisterFailure(message = M.CHECK_THE_DATA),
            registerFailure(ApiError.Http(Service.TURNOS, 400, body, null)),
        )
    }
}
