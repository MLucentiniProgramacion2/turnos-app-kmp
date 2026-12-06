package ar.edu.um.programacion2.turnosapp.core.network

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Cuál de los dos servicios falló (enunciado §8: indisponibilidad de uno de los servicios propios). */
enum class Service(val displayName: String) {
    TURNOS("turnos"),
    CATALOGO("catálogo"),
}

/**
 * Por qué falló un pedido (DPA-04). Siempre dice qué servicio falló. Separa "el pedido no llegó" de "puede haber
 * llegado", que en una operación con efectos no es lo mismo (DPA-07).
 */
sealed interface ApiError {
    val service: Service

    /** Conexión rechazada, sin red o vencido el plazo de conexión: el pedido no llegó. */
    data class CouldNotConnect(override val service: Service) : ApiError

    /** Venció el plazo después de conectar, o se cortó en el medio: el pedido puede haber llegado. */
    data class NoResponse(override val service: Service) : ApiError

    /**
     * Respuesta 4xx o 5xx. [status] es el de la línea de respuesta, no el del cuerpo. [body] es el cuerpo leído como
     * `JsonObject`, o `null` si no vino (los 401 y 403 del filtro de seguridad) o no es un objeto JSON.
     */
    data class Http(
        override val service: Service,
        val status: Int,
        val body: JsonObject?,
        val retryAfterSeconds: Long?,
    ) : ApiError {
        /** El `code` funcional del contrato (§13), si vino. Los 401 y 403 pueden no traerlo. */
        val code: String? get() = stringProperty("code")

        /** Una propiedad de texto del cuerpo, o `null` si falta o no es texto. */
        fun stringProperty(name: String): String? =
            (body?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
    }

    /** Un 2xx cuyo cuerpo no se puede leer. */
    data class Unreadable(override val service: Service) : ApiError
}
