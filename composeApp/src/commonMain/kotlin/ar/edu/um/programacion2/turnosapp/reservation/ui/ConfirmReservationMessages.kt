package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import ar.edu.um.programacion2.turnosapp.core.ui.retryAfterText

/** Lo que ofrece el resumen después de un error al reservar (CU-06). La pantalla navega según la acción. */
sealed interface ConfirmAction {
    /** "Reintentar": manda el mismo pedido. Es seguro: turnos devuelve el proceso de ese turno si ya existe (DPT-17). */
    data object Retry : ConfirmAction

    /** "Elegir otro": vuelve a la disponibilidad, que se recarga al aparecer. */
    data object ChooseAnother : ConfirmAction

    /** "Volver a la búsqueda". */
    data object BackToSearch : ConfirmAction

    /** "Ver la reserva en curso": abre el proceso que bloquea la reserva nueva. */
    data class ViewProcess(val processId: String) : ConfirmAction

    /** "Ver mis reservas". */
    data object MyReservations : ConfirmAction

    /** "Volver" (a la disponibilidad). */
    data object Back : ConfirmAction
}

/** El texto del botón de cada acción. */
fun confirmActionLabel(action: ConfirmAction): String = when (action) {
    ConfirmAction.Retry -> "Reintentar"
    ConfirmAction.ChooseAnother -> "Elegir otro"
    ConfirmAction.BackToSearch -> "Volver a la búsqueda"
    is ConfirmAction.ViewProcess -> "Ver la reserva en curso"
    ConfirmAction.MyReservations -> "Ver mis reservas"
    ConfirmAction.Back -> "Volver"
}

/** Un error al reservar: el mensaje (`null` para el 401: `App` ya vuelve al login) y las acciones que se ofrecen. */
data class ConfirmFailure(val message: String?, val actions: List<ConfirmAction>)

/**
 * La tabla de rechazos y de resultado desconocido de CU-06. Se decide por el status y el `code`, nunca por el `detail`
 * (DPA-04). "No se reservó" va solo donde el contrato dice que no quedó nada o que el intento terminó `FAILED`.
 */
fun confirmReservationFailure(error: ApiError): ConfirmFailure = when (error) {
    // 4f: el pedido no llegó.
    is ApiError.CouldNotConnect ->
        ConfirmFailure("No se pudo conectar con el servicio de turnos. No se reservó", listOf(ConfirmAction.Retry))
    // 4d (DPA-07): puede haber llegado. Un 2xx que no se puede leer también: turnos respondió que lo hizo.
    is ApiError.NoResponse, is ApiError.Unreadable -> unknownOutcome()
    is ApiError.Http -> httpFailure(error)
}

private fun httpFailure(error: ApiError.Http): ConfirmFailure {
    val code = error.code
    return when {
        error.status == 401 -> ConfirmFailure(null, emptyList())
        error.status == 409 && code == "RESERVATION_IN_PROGRESS" -> {
            // Turnos omite el processId si ese proceso terminó justo antes de leerlo.
            val processId = error.stringProperty("processId")
            ConfirmFailure(
                "Ya tenés una reserva en curso para otro turno. Terminala o esperá a que venza",
                listOf(if (processId != null) ConfirmAction.ViewProcess(processId) else ConfirmAction.MyReservations),
            )
        }
        error.status == 409 && code == "SLOT_NOT_AVAILABLE" -> chooseAnother("Otra persona tomó ese turno")
        error.status == 409 && code == "RESERVATION_EXPIRED" -> chooseAnother("El turno se liberó antes de confirmarse")
        error.status == 400 && code == "INVALID_SLOT" ->
            chooseAnother("Ese turno ya no es válido: pudo haber empezado o cambiado la agenda")
        error.status == 400 && code == "INVALID_DATE_RANGE" -> chooseAnother("Esa fecha ya no se puede reservar")
        error.status == 400 && code == "PROFESSIONAL_DISABLED" ->
            ConfirmFailure("Este profesional ya no está atendiendo", listOf(ConfirmAction.BackToSearch))
        error.status == 404 && code == "PROFESSIONAL_NOT_FOUND" ->
            ConfirmFailure("El profesional ya no existe", listOf(ConfirmAction.BackToSearch))
        error.status == 409 && code == "PROFILE_INCOMPLETE" ->
            ConfirmFailure("Tu nombre o apellido no sirven para reservar", listOf(ConfirmAction.Back))
        error.status == 400 && code == "VALIDATION_ERROR" ->
            ConfirmFailure("No se pudo armar la reserva", listOf(ConfirmAction.Back))
        error.status == 503 && code == "CATALOG_UNAVAILABLE" -> ConfirmFailure(
            "No se pudo consultar el catálogo de profesionales. No se reservó. " +
                retryAfterText(error.retryAfterSeconds, "Probá en un rato"),
            listOf(ConfirmAction.Retry),
        )
        error.status == 503 && code == "CATEDRA_UNAVAILABLE" ->
            ConfirmFailure("El sistema de turnos de la cátedra no responde. No se reservó", listOf(ConfirmAction.Retry))
        error.status == 502 && code == "UPSTREAM_INVALID_RESPONSE" ->
            ConfirmFailure("Un servicio respondió de una forma inesperada. No se reservó", listOf(ConfirmAction.Retry))
        // 4c: no se sabe si la cátedra creó el hold; si lo creó, vence solo.
        error.status == 503 && code == "HOLD_OUTCOME_UNKNOWN" -> chooseAnother(
            "La cátedra no respondió. El horario puede quedar bloqueado unos minutos: te conviene elegir otro",
        )
        // 4e: con o sin code. El detail a veces avisa que el hold se creó, pero no se decide por el detail.
        error.status == 500 -> ConfirmFailure(
            "Hubo un error al reservar. El horario puede quedar bloqueado unos minutos. Revisá Mis reservas",
            listOf(ConfirmAction.MyReservations),
        )
        // Un code que la tabla no nombra: no se sabe qué quedó. Reintentar es seguro (DPT-17) y Mis reservas lo muestra.
        else -> ConfirmFailure(commonErrorMessage(error), listOf(ConfirmAction.Retry, ConfirmAction.MyReservations))
    }
}

private fun chooseAnother(message: String) = ConfirmFailure(message, listOf(ConfirmAction.ChooseAnother))

private fun unknownOutcome() =
    ConfirmFailure("No sabemos si la reserva se inició", listOf(ConfirmAction.Retry, ConfirmAction.MyReservations))
