package ar.edu.um.programacion2.turnosapp.auth.ui

import ar.edu.um.programacion2.turnosapp.auth.network.model.RegisterRequest
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Los campos del formulario de registro (CU-01). */
enum class RegisterField { LOGIN, PASSWORD, PASSWORD_CONFIRMATION, FIRST_NAME, LAST_NAME, EMAIL, IMAGE_URL }

/** Lo que escribió el usuario, tal cual. Se recorta al validar y al armar el pedido; las contraseñas, nunca. */
data class RegisterForm(
    val login: String = "",
    val password: String = "",
    val passwordConfirmation: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val email: String = "",
    val imageUrl: String = "",
) {
    /** Las dos contraseñas salen del estado (DPA-10). */
    fun withoutPasswords(): RegisterForm = copy(password = "", passwordConfirmation = "")

    /** Con `langKey` en `"es"` y sin `imageUrl` si quedó vacía. */
    fun toRequest(): RegisterRequest = RegisterRequest.of(
        login = login.trim(),
        password = password,
        firstName = firstName.trim(),
        lastName = lastName.trim(),
        email = email.trim(),
        imageUrl = imageUrl,
    )

    /** El `toString()` de un `data class` mostraría las contraseñas (DPA-10). */
    override fun toString(): String =
        "RegisterForm(login=$login, password=${mask(password)}, passwordConfirmation=${mask(passwordConfirmation)}, " +
            "firstName=$firstName, lastName=$lastName, email=$email, imageUrl=$imageUrl)"

    private fun mask(text: String) = if (text.isEmpty()) "" else "***"
}

object RegisterMessages {
    const val LOGIN_EMPTY = "Escribí un usuario"
    const val LOGIN_LENGTH = "El usuario tiene que tener de 3 a 50 caracteres"
    const val LOGIN_REJECTED = "Ese usuario tiene caracteres que no se aceptan"
    const val LOGIN_TAKEN = "Ese usuario ya existe"
    const val PASSWORD_EMPTY = "Escribí una contraseña"
    const val PASSWORD_LENGTH = "La contraseña tiene que tener de 4 a 100 caracteres"
    const val CONFIRMATION_EMPTY = "Repetí la contraseña"
    const val CONFIRMATION_MISMATCH = "Las contraseñas no coinciden"
    const val FIRST_NAME_EMPTY = "Escribí tu nombre"
    const val FIRST_NAME_LENGTH = "El nombre tiene que tener de 2 a 50 caracteres"
    const val LAST_NAME_EMPTY = "Escribí tu apellido"
    const val LAST_NAME_LENGTH = "El apellido tiene que tener de 2 a 50 caracteres"
    const val EMAIL_EMPTY = "Escribí tu email"
    const val EMAIL_INVALID = "Escribí un email válido"
    const val EMAIL_LENGTH = "El email tiene que tener de 5 a 254 caracteres"
    const val EMAIL_TAKEN = "Ese email ya está registrado"
    const val IMAGE_URL_LENGTH = "La URL tiene que tener hasta 256 caracteres"
    const val CHECK_THE_DATA = "Revisá los datos"
    const val ACCOUNT_CREATED = "Cuenta creada. Ya podés iniciar sesión"
}

/**
 * Lo que la app puede revisar sin el servidor (CU-01, paso 3), con los límites de turnos (DPT-02, DPT-20). Los
 * caracteres del usuario no se revisan: los decide turnos (4d), y uno más estricto acá rechazaría logins válidos.
 * El email solo se revisa por su forma general (algo, `@`, algo); el resto lo decide el `@Email` de turnos.
 */
fun validateRegistration(form: RegisterForm): Map<RegisterField, String> = buildMap {
    val login = form.login.trim()
    when {
        login.isEmpty() -> put(RegisterField.LOGIN, RegisterMessages.LOGIN_EMPTY)
        login.length !in 3..50 -> put(RegisterField.LOGIN, RegisterMessages.LOGIN_LENGTH)
    }
    when {
        form.password.isEmpty() -> put(RegisterField.PASSWORD, RegisterMessages.PASSWORD_EMPTY)
        form.password.length !in 4..100 -> put(RegisterField.PASSWORD, RegisterMessages.PASSWORD_LENGTH)
    }
    when {
        form.passwordConfirmation.isEmpty() ->
            put(RegisterField.PASSWORD_CONFIRMATION, RegisterMessages.CONFIRMATION_EMPTY)
        form.passwordConfirmation != form.password ->
            put(RegisterField.PASSWORD_CONFIRMATION, RegisterMessages.CONFIRMATION_MISMATCH)
    }
    val firstName = form.firstName.trim()
    when {
        firstName.isEmpty() -> put(RegisterField.FIRST_NAME, RegisterMessages.FIRST_NAME_EMPTY)
        firstName.length !in 2..50 -> put(RegisterField.FIRST_NAME, RegisterMessages.FIRST_NAME_LENGTH)
    }
    val lastName = form.lastName.trim()
    when {
        lastName.isEmpty() -> put(RegisterField.LAST_NAME, RegisterMessages.LAST_NAME_EMPTY)
        lastName.length !in 2..50 -> put(RegisterField.LAST_NAME, RegisterMessages.LAST_NAME_LENGTH)
    }
    val email = form.email.trim()
    when {
        email.isEmpty() -> put(RegisterField.EMAIL, RegisterMessages.EMAIL_EMPTY)
        !EMAIL_SHAPE.matches(email) -> put(RegisterField.EMAIL, RegisterMessages.EMAIL_INVALID)
        email.length !in 5..254 -> put(RegisterField.EMAIL, RegisterMessages.EMAIL_LENGTH)
    }
    if (form.imageUrl.trim().length > 256) put(RegisterField.IMAGE_URL, RegisterMessages.IMAGE_URL_LENGTH)
}

private val EMAIL_SHAPE = Regex("^[^\\s@]+@[^\\s@]+$")

/**
 * Cómo se muestra un registro rechazado: errores por campo, o un mensaje general y si va la indicación para
 * reintentar.
 */
data class RegisterFailure(
    val fieldErrors: Map<RegisterField, String> = emptyMap(),
    val message: String? = null,
    val showRetryHint: Boolean = false,
)

/**
 * CU-01, 4a (DPA-04). Los tres errores de JHipster sin `code` se reconocen por el final de `type`; el
 * `VALIDATION_ERROR`, por el `field` de cada `fieldError`, con el mensaje propio de la app para ese campo (nunca el
 * `message` del servidor, que sale en el idioma de la JVM). El resto, el mensaje común con la indicación para
 * reintentar: las contraseñas se borraron (DPA-10), así que reintentar es escribirlas de nuevo y tocar "Registrarme".
 */
fun registerFailure(error: ApiError): RegisterFailure {
    if (error is ApiError.Http && error.status == 400) {
        val type = error.stringProperty("type").orEmpty()
        when {
            type.endsWith("/login-already-used") ->
                return RegisterFailure(mapOf(RegisterField.LOGIN to RegisterMessages.LOGIN_TAKEN))
            type.endsWith("/email-already-used") ->
                return RegisterFailure(mapOf(RegisterField.EMAIL to RegisterMessages.EMAIL_TAKEN))
            type.endsWith("/invalid-password") ->
                return RegisterFailure(mapOf(RegisterField.PASSWORD to RegisterMessages.PASSWORD_LENGTH))
        }
        if (error.code == "VALIDATION_ERROR") return validationFailure(error.body)
    }
    return RegisterFailure(message = commonErrorMessage(error), showRetryHint = true)
}

/** Cada `field` conocido, a su campo con el mensaje propio; uno desconocido (o ninguno), a "Revisá los datos". */
private fun validationFailure(body: JsonObject?): RegisterFailure {
    val fields = (body?.get("fieldErrors") as? JsonArray).orEmpty()
        .mapNotNull { ((it as? JsonObject)?.get("field") as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
    val fieldErrors = mutableMapOf<RegisterField, String>()
    var unknown = fields.isEmpty()
    for (field in fields) {
        when (field) {
            "login" -> fieldErrors[RegisterField.LOGIN] = RegisterMessages.LOGIN_REJECTED
            "password" -> fieldErrors[RegisterField.PASSWORD] = RegisterMessages.PASSWORD_LENGTH
            "firstName" -> fieldErrors[RegisterField.FIRST_NAME] = RegisterMessages.FIRST_NAME_LENGTH
            "lastName" -> fieldErrors[RegisterField.LAST_NAME] = RegisterMessages.LAST_NAME_LENGTH
            "email" -> fieldErrors[RegisterField.EMAIL] = RegisterMessages.EMAIL_INVALID
            "imageUrl" -> fieldErrors[RegisterField.IMAGE_URL] = RegisterMessages.IMAGE_URL_LENGTH
            else -> unknown = true // langKey (fijo en "es") u otro que la app no muestra
        }
    }
    return RegisterFailure(fieldErrors, message = if (unknown) RegisterMessages.CHECK_THE_DATA else null)
}
