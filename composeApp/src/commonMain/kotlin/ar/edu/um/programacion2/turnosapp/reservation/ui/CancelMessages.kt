package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess

/** Qué hace la pantalla después de una cancelación que falló (columna "Qué pasa después" de CU-10). */
enum class CancelFailureEffect {
    /** El diálogo sigue abierto con el mensaje y "Reintentar" (y "Actualizar" si el resultado es incierto). */
    STAY_IN_DIALOG,

    /** Cierra el diálogo, deja el mensaje y relee el proceso una vez (DPA-12). */
    REREAD,

    /** `404 RESERVATION_PROCESS_NOT_FOUND`: "No encontramos esa reserva" con "Ir a Mis reservas". */
    NOT_FOUND,

    /** `401`: `App` vuelve al login (CU-03); la pantalla no muestra nada propio. */
    SESSION_ENDED,
}

/**
 * El resultado de una cancelación que falló: el mensaje (o `null`), qué hacer después y si **puede que se haya
 * cancelado** ([uncertain]). Con un resultado incierto, si una relectura todavía la muestra confirmada, la pantalla lo
 * dice ([STILL_CONFIRMED_TEXT]) en vez de afirmar que no se canceló.
 */
data class CancelFailure(
    val message: String?,
    val effect: CancelFailureEffect,
    val uncertain: Boolean = false,
    /** `409 RESERVATION_NOT_CANCELLABLE`: si la relectura la sigue mostrando confirmada, hay que ir a Mis reservas. */
    val notCancellable: Boolean = false,
)

/** Largo máximo del motivo: el de turnos y la cátedra (`reason`, hasta 500). */
const val CANCEL_REASON_MAX_LENGTH = 500

const val NOT_CANCELLABLE_TEXT = "Esta reserva ya no se puede cancelar"

/** `409` y la relectura la sigue mostrando confirmada: la cátedra dijo que no; la convergencia de turnos lo corrige. */
const val NOT_CANCELLABLE_STILL_CONFIRMED_TEXT =
    "Esta reserva ya no se puede cancelar. Revisá Mis reservas en unos minutos"

/**
 * Después de un resultado incierto, una relectura la sigue mostrando confirmada. Releer lee solo lo local de turnos,
 * que sigue `CONFIRMED` hasta que llega el evento de la cátedra o converge Mis reservas (CU-10).
 */
const val STILL_CONFIRMED_TEXT =
    "Todavía figura confirmada. Si la cancelación llegó a la cátedra, se va a ver en Mis reservas en unos minutos"

/** El envío que falló llevaba motivo y el diálogo sigue abierto: el motivo salió del estado al mandarlo (DPA-10). */
const val REASON_CLEARED_TEXT = "El motivo se borró al enviar. Escribilo de nuevo si querés incluirlo"

/** Paso 1: "¿Cancelar el turno del Mar 26/1/2027 a las 11:30 con Martin Rivas?". */
fun cancelQuestion(process: ReservationProcess): String =
    "¿Cancelar el turno del ${appointmentText(process)} con " +
        "${process.professional.firstName} ${process.professional.lastName}?"

/** El diálogo mientras se manda la cancelación. */
const val CANCELLING_TEXT = "Cancelando la reserva..."

/**
 * La tabla de flujos alternativos de CU-10: status y `code` → mensaje, efecto y si el resultado es incierto. Se decide
 * por el status y el `code`, nunca por el `detail` (DPA-04). Distingue "no se canceló" (no llegó a la cátedra) de
 * "puede que se haya cancelado" (llegó y no se sabe), como turnos con sus dos `code`.
 */
fun cancelFailure(error: ApiError): CancelFailure = when (error) {
    is ApiError.CouldNotConnect -> CancelFailure(
        "No se pudo conectar con el servicio de turnos. La reserva no se canceló",
        CancelFailureEffect.STAY_IN_DIALOG,
    )
    // Sin respuesta, o una respuesta que no se puede leer: no sabemos si se canceló (DPA-07). Reintentar es seguro.
    is ApiError.NoResponse -> CancelFailure(
        "El servicio de turnos no respondió. Puede que se haya cancelado",
        CancelFailureEffect.STAY_IN_DIALOG,
        uncertain = true,
    )
    is ApiError.Unreadable -> CancelFailure(
        "El servicio de turnos respondió algo inesperado. Puede que se haya cancelado",
        CancelFailureEffect.STAY_IN_DIALOG,
        uncertain = true,
    )
    is ApiError.Http -> httpCancelFailure(error)
}

private fun httpCancelFailure(error: ApiError.Http): CancelFailure = when {
    error.status == 401 -> CancelFailure(null, CancelFailureEffect.SESSION_ENDED)
    error.status == 404 && error.code == "RESERVATION_PROCESS_NOT_FOUND" ->
        CancelFailure(null, CancelFailureEffect.NOT_FOUND)
    // No debería pasar: el campo tiene el mismo límite.
    error.status == 400 && error.code == "VALIDATION_ERROR" ->
        CancelFailure("El motivo puede tener hasta 500 caracteres", CancelFailureEffect.STAY_IN_DIALOG)
    // El estado que trae `processStatus` no se usa: la relectura trae el proceso entero (DPA-12).
    error.status == 409 && error.code == "RESERVATION_NOT_CANCELLABLE" ->
        CancelFailure(NOT_CANCELLABLE_TEXT, CancelFailureEffect.REREAD, notCancellable = true)
    error.status == 503 && error.code == "CATEDRA_UNAVAILABLE" ->
        CancelFailure("La cátedra no responde. La reserva no se canceló", CancelFailureEffect.STAY_IN_DIALOG)
    error.status == 503 && error.code == "CANCELLATION_OUTCOME_UNKNOWN" -> CancelFailure(
        "La cátedra no respondió. Puede que se haya cancelado",
        CancelFailureEffect.STAY_IN_DIALOG,
        uncertain = true,
    )
    // 500 y 502: puede ser una cancelación aplicada en la cátedra que turnos no pudo guardar. Lo mismo para un error
    // que la tabla no conoce: la app no afirma que no se canceló.
    else -> CancelFailure(
        "No se pudo confirmar la cancelación. Revisá Mis reservas en unos minutos",
        CancelFailureEffect.REREAD,
        uncertain = true,
    )
}
