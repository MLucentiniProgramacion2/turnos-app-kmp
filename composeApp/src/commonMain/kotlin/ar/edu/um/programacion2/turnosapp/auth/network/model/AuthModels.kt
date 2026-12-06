package ar.edu.um.programacion2.turnosapp.auth.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Cuerpo de `POST /api/authenticate` (`LoginVM` de turnos). [rememberMe] no tiene valor por defecto para que siempre se
 * mande; [of] lo pone en `false` a propósito (DPA-03). El `toString()` no muestra la contraseña (DPA-10).
 */
@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
    val rememberMe: Boolean,
) {
    override fun toString(): String = "LoginRequest(username=$username, rememberMe=$rememberMe)"

    companion object {
        /** Sin "recordarme": un token de 30 días no tiene sentido si solo vive en memoria; así turnos lo emite por 24 h. */
        fun of(username: String, password: String) = LoginRequest(username, password, rememberMe = false)
    }
}

/** Respuesta de `POST /api/authenticate`: `{ "id_token": "..." }`. El `toString()` no muestra el token. */
@Serializable
data class TokenResponse(
    @SerialName("id_token") val idToken: String,
) {
    override fun toString(): String = "TokenResponse(idToken=***)"
}

/**
 * Cuerpo de `POST /api/register` (`ManagedUserVM` de turnos, CU-01). [imageUrl] es `null` si no se completó y entonces
 * no se manda (el `Json` no escribe un valor igual al de por defecto). [langKey] no tiene valor por defecto para que
 * siempre se mande; [of] lo fija en `"es"`. El `toString()` no muestra la contraseña.
 */
@Serializable
data class RegisterRequest(
    val login: String,
    val password: String,
    val firstName: String,
    val lastName: String,
    val email: String,
    val langKey: String,
    val imageUrl: String? = null,
) {
    override fun toString(): String =
        "RegisterRequest(login=$login, firstName=$firstName, lastName=$lastName, email=$email, langKey=$langKey, " +
            "imageUrl=$imageUrl)"

    companion object {
        /** La app está en español y no ofrece otro idioma. */
        const val LANG_KEY = "es"

        /** Con `langKey` en `"es"` y sin `imageUrl` si quedó vacía. */
        fun of(
            login: String,
            password: String,
            firstName: String,
            lastName: String,
            email: String,
            imageUrl: String,
        ) = RegisterRequest(
            login = login,
            password = password,
            firstName = firstName,
            lastName = lastName,
            email = email,
            langKey = LANG_KEY,
            imageUrl = imageUrl.trim().ifEmpty { null },
        )
    }
}

/**
 * Lo que la app usa de `GET /api/account` (DPA-16): login, nombre y apellido, tal como los tiene turnos. El resto de los
 * campos se ignora (`ignoreUnknownKeys`). Nombre y apellido toleran faltar (un usuario creado por JHipster puede no
 * tenerlos).
 */
@Serializable
data class Account(
    val login: String,
    val firstName: String? = null,
    val lastName: String? = null,
)
