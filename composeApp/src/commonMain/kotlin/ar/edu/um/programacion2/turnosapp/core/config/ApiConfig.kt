package ar.edu.um.programacion2.turnosapp.core.config

import io.ktor.http.Url

/**
 * Las URL base de los dos servicios (DPA-11). Las arma `TurnosApplication` con lo que deja la opción de build
 * `turnosapp.target` en `BuildConfig`, sin `expect`/`actual`: es un valor, no un comportamiento de la plataforma.
 *
 * El motor CIO de Ktor no respeta `network_security_config.xml` (medido en el issue #5): abre sus propios sockets y
 * llega por HTTP a cualquier host. Por eso la regla "HTTP sin TLS solo hacia la computadora" la garantiza este
 * control, y el XML queda como declaración para cualquier otro cliente.
 */
class ApiConfig(
    val turnosBaseUrl: String,
    val catalogoBaseUrl: String,
) {
    init {
        require(isAllowedBaseUrl(turnosBaseUrl)) { "URL base de turnos no permitida: $turnosBaseUrl" }
        require(isAllowedBaseUrl(catalogoBaseUrl)) { "URL base del catálogo no permitida: $catalogoBaseUrl" }
    }

    companion object {
        /** Los únicos hosts a los que se permite HTTP sin TLS: el emulador (10.0.2.2) y `adb reverse` (localhost). */
        val CLEARTEXT_HOSTS: Set<String> = setOf("10.0.2.2", "localhost")

        /** Una URL `http` solo puede ir a [CLEARTEXT_HOSTS]; una `https`, a cualquier host. Otro esquema, nunca. */
        fun isAllowedBaseUrl(url: String): Boolean {
            val scheme = url.substringBefore("://", missingDelimiterValue = "")
            if (scheme != "http" && scheme != "https") return false
            val host = runCatching { Url(url).host }.getOrNull() ?: return false
            return scheme == "https" || host in CLEARTEXT_HOSTS
        }
    }
}
