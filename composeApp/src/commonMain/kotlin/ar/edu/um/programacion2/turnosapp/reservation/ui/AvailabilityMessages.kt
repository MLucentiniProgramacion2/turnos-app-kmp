package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus

/**
 * El texto de un día sin botones (DPA-13). `null` para `AVAILABLE`, que muestra un botón por turno. La app decide por el
 * estado, no por si `slots` está vacío.
 */
fun dayStatusText(status: DayStatus): String? = when (status) {
    DayStatus.AVAILABLE -> null
    DayStatus.NO_SCHEDULE -> "No atiende este día"
    DayStatus.DAY_OVER -> "Ya no quedan turnos hoy"
    DayStatus.FULLY_BOOKED -> "Sin turnos libres"
    DayStatus.UNKNOWN -> "Sin turnos disponibles"
}

/** Qué ofrece la pantalla de la disponibilidad después de un error (columna "Qué ofrece" de CU-05). */
enum class AvailabilityAction { RETRY, BACK }

/**
 * Un error de la disponibilidad, ya traducido. [message] es `null` en el 401: la sesión se cierra y `App` vuelve al
 * login con su aviso (CU-03), así que la pantalla no muestra nada propio.
 */
data class AvailabilityFailure(val message: String?, val action: AvailabilityAction)

/**
 * La tabla de "Flujos alternativos" de CU-05 (DPA-04): se decide por el status y el `code`, nunca por el `detail`. Los
 * errores que la tabla no nombra (un `code` desconocido) ofrecen "Reintentar": es una consulta sin efectos.
 */
fun availabilityFailure(error: ApiError): AvailabilityFailure {
    if (error !is ApiError.Http) return AvailabilityFailure(commonErrorMessage(error), AvailabilityAction.RETRY)
    return when {
        error.status == 401 -> AvailabilityFailure(null, AvailabilityAction.RETRY)
        error.status == 400 && error.code == "PROFESSIONAL_DISABLED" ->
            AvailabilityFailure("Este profesional ya no está atendiendo", AvailabilityAction.BACK)
        error.status == 404 && error.code == "PROFESSIONAL_NOT_FOUND" ->
            AvailabilityFailure("El profesional ya no existe", AvailabilityAction.BACK)
        // La app arma el rango con el "hoy" de Mendoza: si turnos lo rechaza, el reloj del teléfono está mal.
        error.status == 400 && error.code == "INVALID_DATE_RANGE" ->
            AvailabilityFailure("Revisá la fecha y la hora del teléfono", AvailabilityAction.RETRY)
        error.status == 400 && error.code == "VALIDATION_ERROR" ->
            AvailabilityFailure(commonErrorMessage(error), AvailabilityAction.BACK)
        else -> AvailabilityFailure(commonErrorMessage(error), AvailabilityAction.RETRY)
    }
}
