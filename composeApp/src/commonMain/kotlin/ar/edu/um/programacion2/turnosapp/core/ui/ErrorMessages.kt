package ar.edu.um.programacion2.turnosapp.core.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError

/**
 * El mensaje común de un error (tabla "Errores" de `docs/use-cases/README.md`, DPA-04). Cada ViewModel resuelve
 * primero lo propio de su caso (por ejemplo, el 401 del login o los 400 del registro) y para el resto usa esta
 * función. Se decide por el status y el `code`, nunca por el `detail`, que no se muestra.
 */
fun commonErrorMessage(error: ApiError): String {
    val service = error.service.displayName
    return when (error) {
        is ApiError.CouldNotConnect -> "No se pudo conectar con el servicio de $service"
        is ApiError.NoResponse -> "El servicio de $service no respondió"
        is ApiError.Unreadable -> "El servicio de $service respondió algo inesperado"
        is ApiError.Http -> httpMessage(error, service)
    }
}

private fun httpMessage(error: ApiError.Http, service: String): String = when {
    error.status == 401 -> SESSION_EXPIRED_MESSAGE
    error.status == 403 -> "No tenés permiso para esta operación"
    error.status == 503 && error.code == "CATALOG_NOT_INITIALIZED" ->
        "El catálogo todavía no está disponible. " + retryAfterText(error.retryAfterSeconds, "Probá en un rato")
    error.status == 503 && error.code == "CATALOG_UNAVAILABLE" ->
        "No se pudo consultar el catálogo de profesionales. " + retryAfterText(error.retryAfterSeconds, "Probá en un rato")
    error.status == 503 && error.code == "CATEDRA_UNAVAILABLE" ->
        "El sistema de turnos de la cátedra no responde. Probá en un rato"
    error.status == 502 && error.code == "UPSTREAM_INVALID_RESPONSE" ->
        "Un servicio respondió de una forma inesperada. Probá de nuevo"
    error.status >= 500 -> "El servicio de $service tuvo un error. Probá de nuevo"
    else -> "No se pudo completar la operación en el servicio de $service"
}

/** "Probá en N segundos" si vino `Retry-After`; si no, el texto sin tiempo. */
internal fun retryAfterText(seconds: Long?, withoutTime: String): String = when {
    seconds == null || seconds <= 0 -> withoutTime
    seconds == 1L -> "Probá en 1 segundo"
    else -> "Probá en $seconds segundos"
}

/** El aviso del login cuando un pedido autenticado responde 401 (CU-03). */
const val SESSION_EXPIRED_MESSAGE = "Tu sesión venció. Iniciá sesión de nuevo"
