@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.time.formatInstant
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import kotlin.time.ExperimentalTime

/**
 * El texto principal de cada estado (tabla del paso 2 de CU-07). `phoneRequest.message` y `rejection.message` se
 * muestran tal cual, con un texto propio si faltan (DPA-04).
 */
fun processStatusText(process: ReservationProcess): String = when (process.status) {
    ProcessStatus.CREATING_HOLD, ProcessStatus.HOLD_CREATED, ProcessStatus.WAITING_FOR_PHONE_REQUEST ->
        "Reservando el turno..."
    ProcessStatus.PHONE_REQUESTED -> process.phoneRequest?.message.nonBlankOr("Ingresá un teléfono para continuar")
    ProcessStatus.PHONE_SUBMITTED -> "Teléfono enviado. Esperando la confirmación..."
    ProcessStatus.PHONE_REJECTED -> process.rejection?.message.nonBlankOr("El teléfono fue rechazado")
    ProcessStatus.UNKNOWN -> "Procesando..."
    ProcessStatus.CONFIRMED -> "Turno confirmado"
    ProcessStatus.CANCELLED -> "Reserva cancelada"
    ProcessStatus.EXPIRED -> "La reserva venció sin completarse"
    ProcessStatus.INVALID -> "La cátedra anuló la reserva"
    ProcessStatus.FAILED -> "No se pudo reservar el turno"
}

/**
 * Las líneas que acompañan al texto del estado: cuándo se confirmó, el motivo y la fecha de la cancelación, y lo que
 * agrega la app según `closing.reason`.
 */
fun processDetails(process: ReservationProcess): List<String> = buildList {
    when (process.status) {
        ProcessStatus.CONFIRMED -> process.confirmation?.confirmedAt?.let { add("Confirmado el ${formatInstant(it)}") }
        ProcessStatus.CANCELLED -> {
            process.cancellation?.reason?.takeIf { it.isNotBlank() }?.let { add("Motivo: $it") }
            process.cancellation?.cancelledAt?.let { add("Cancelada el ${formatInstant(it)}") }
        }
        else -> Unit
    }
    closingReasonText(process.closing?.reason)?.let { add(it) }
}

/**
 * Lo que agrega la app según `closing.reason`, que es un código y no un texto para mostrar (CU-07). Para el resto,
 * incluidos los de `EXPIRED` e `INVALID`, nada: queda el mensaje del estado.
 */
fun closingReasonText(reason: String?): String? = when (reason) {
    "HOLD_OUTCOME_UNKNOWN" -> "El horario puede quedar bloqueado unos minutos"
    "SLOT_ALREADY_HELD", "SLOT_ALREADY_RESERVED" -> "Otra persona tomó ese turno"
    "INVALID_SLOT", "PROFESSIONAL_DISABLED", "PROFESSIONAL_NOT_FOUND" -> "El turno o el profesional ya no están habilitados"
    else -> null
}

/** 3f: la cuenta regresiva llegó a cero con el proceso intermedio. El vencimiento lo decide la cátedra. */
const val COUNTDOWN_OVER_TEXT = "Venció el tiempo. Esperando la respuesta de la cátedra..."

/**
 * 3a: de qué tipo es un error de la consulta (DPA-04): si el pedido no llegó o no hubo respuesta, o si turnos respondió
 * con un error. Los que cortan (3b y 3c) los separa antes el ViewModel.
 */
fun pollProblemOf(error: ApiError): PollProblem = when (error) {
    is ApiError.CouldNotConnect, is ApiError.NoResponse -> PollProblem.NO_CONNECTION
    is ApiError.Http, is ApiError.Unreadable -> PollProblem.ERROR_RESPONSE
}

/** El aviso de 3a. En los dos casos se sigue consultando. */
fun pollProblemText(problem: PollProblem): String = when (problem) {
    PollProblem.NO_CONNECTION -> "Sin conexión con el servicio de turnos, reintentando..."
    PollProblem.ERROR_RESPONSE -> "El servicio de turnos respondió con un error, reintentando..."
}

/** 3d y 3e: se cortó la consulta con el proceso intermedio. */
const val TIMED_OUT_TEXT = "No recibimos la respuesta a tiempo. Revisá Mis reservas en unos minutos"

/** 3b: el proceso no existe o es de otro usuario. */
const val NOT_FOUND_TEXT = "No encontramos esa reserva"

private fun String?.nonBlankOr(fallback: String): String = this?.takeIf { it.isNotBlank() } ?: fallback
