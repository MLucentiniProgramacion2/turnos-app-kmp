package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.time.formatDayLabelWithYear
import ar.edu.um.programacion2.turnosapp.core.time.formatTime
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess

/**
 * Los grupos del selector de Mis reservas (CU-09, paso 1): el usuario piensa en "en curso", "confirmadas" y
 * "terminadas", no en los 11 estados de turnos. [statuses] es lo que se manda en `status`; vacío es "todos".
 */
enum class ReservationFilter(val label: String, val statuses: List<ProcessStatus>) {
    ALL("Todas", emptyList()),
    IN_PROGRESS(
        "En curso",
        listOf(
            ProcessStatus.CREATING_HOLD,
            ProcessStatus.HOLD_CREATED,
            ProcessStatus.WAITING_FOR_PHONE_REQUEST,
            ProcessStatus.PHONE_REQUESTED,
            ProcessStatus.PHONE_SUBMITTED,
            ProcessStatus.PHONE_REJECTED,
        ),
    ),
    CONFIRMED("Confirmadas", listOf(ProcessStatus.CONFIRMED)),
    FINISHED(
        "Terminadas",
        listOf(ProcessStatus.CANCELLED, ProcessStatus.EXPIRED, ProcessStatus.INVALID, ProcessStatus.FAILED),
    ),
}

/**
 * El estado de un proceso en palabras, para la lista (paso 4). Uno que la app no conoce no rompe la lista (3d): dice
 * "Estado desconocido" y, al tocarlo, CU-07 lo trata como intermedio.
 */
fun reservationStatusLabel(status: ProcessStatus): String = when (status) {
    ProcessStatus.CREATING_HOLD,
    ProcessStatus.HOLD_CREATED,
    ProcessStatus.WAITING_FOR_PHONE_REQUEST,
    -> "Reservando el turno"
    ProcessStatus.PHONE_REQUESTED -> "Esperando tu teléfono"
    ProcessStatus.PHONE_SUBMITTED -> "Teléfono enviado"
    ProcessStatus.PHONE_REJECTED -> "Teléfono rechazado"
    ProcessStatus.CONFIRMED -> "Confirmada"
    ProcessStatus.CANCELLED -> "Cancelada"
    ProcessStatus.EXPIRED -> "Vencida"
    ProcessStatus.INVALID -> "Anulada por la cátedra"
    ProcessStatus.FAILED -> "No se pudo reservar"
    ProcessStatus.UNKNOWN -> "Estado desconocido"
}

/**
 * Si el proceso lleva la marca de "en curso" (paso 4): todavía falta algo. Es todo lo que no está asentado, también un
 * estado desconocido, que se trata como intermedio (DPA-04).
 */
fun isInProgress(status: ProcessStatus): Boolean = !status.isSettled

/** El turno de una fila, como "Mar 26/1/2027 a las 11:30". */
fun appointmentText(process: ReservationProcess): String =
    "${formatDayLabelWithYear(process.appointment.date)} a las ${formatTime(process.appointment.startTime)}"

/**
 * "Cargar más" (paso 5, DPA-14): agrega [received] a [current] en el orden del backend, sin los `id` que ya están.
 * Entre dos páginas puede entrar un proceso nuevo que corre las páginas, y la siguiente repite el último de la anterior
 * (5a).
 */
fun appendPage(current: List<ReservationProcess>, received: List<ReservationProcess>): List<ReservationProcess> {
    val seen = current.mapTo(HashSet()) { it.id }
    return current + received.filter { seen.add(it.id) }
}

/**
 * Los errores de la lista (2a). El 401 no tiene mensaje: `App` ya vuelve al login (CU-03). El 400 no debería pasar (los
 * grupos de estados son fijos). El resto, el mensaje común, que dice qué servicio falló.
 */
fun myReservationsErrorMessage(error: ApiError): String? = when {
    error is ApiError.Http && error.status == 401 -> null
    error is ApiError.Http && error.status == 400 && error.code == "VALIDATION_ERROR" -> "No se pudo cargar la lista"
    else -> commonErrorMessage(error)
}

/** 3b: la lista vacía, sin filtro o con uno. */
fun emptyListText(filter: ReservationFilter): String =
    if (filter == ReservationFilter.ALL) "Todavía no tenés reservas" else "No tenés reservas en este grupo"

/** 3a: turnos no pudo actualizar con la cátedra. No es un error: la lista se muestra igual. */
const val CATEDRA_NOT_UP_TO_DATE_TEXT = "No se pudo actualizar con la cátedra. Puede que algún estado esté atrasado"
