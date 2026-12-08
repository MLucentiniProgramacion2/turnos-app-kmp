package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage

/** Qué hace la pantalla después de un envío del teléfono que falló (columna "Qué pasa después" de CU-08). */
enum class PhoneFailureEffect {
    /** Sigue consultando como siempre; el formulario sigue al estado del proceso. */
    RESUME,

    /** Relee el proceso en el momento y sigue (DPA-12): `409 RESERVATION_PROCESS_CLOSED`. */
    REREAD,

    /**
     * `409 RESERVATION_EXPIRED`: turnos confirmó que pasó `expiresAt`. El formulario no vuelve más, aunque la cuenta
     * regresiva todavía muestre tiempo (reloj del teléfono atrasado). Relee el proceso y sigue: turnos no lo cierra por
     * esto, lo cierra el evento de vencimiento o el corte de CU-07.
     */
    DEADLINE_PASSED,

    /** `404 RESERVATION_PROCESS_NOT_FOUND`: "No encontramos esa reserva" con "Ir a Mis reservas"; deja de consultar. */
    NOT_FOUND,

    /** `401`: `App` vuelve al login (CU-03); la pantalla no muestra nada propio. */
    SESSION_ENDED,
}

/** El resultado de un envío que falló: el mensaje bajo el formulario (o `null`) y qué hacer después. */
data class PhoneFailure(val message: String?, val effect: PhoneFailureEffect)

const val INVALID_PHONE_TEXT = "El teléfono no es válido"

/** El envío en curso: el campo ya está vacío (DPA-10). */
const val SENDING_PHONE_TEXT = "Enviando el teléfono..."

/** Decisión 7c: la cuenta llegó a cero con el formulario a la vista. Turnos decide si todavía lo acepta. */
const val PHONE_COUNTDOWN_OVER_TEXT =
    "El tiempo para completar la reserva parece haber terminado. Podés intentar enviarlo igual."

/** Después de `409 RESERVATION_EXPIRED`, junto con el texto de 3f de CU-07. */
const val PHONE_DEADLINE_PASSED_TEXT = "Venció el tiempo para enviar el teléfono"

/**
 * La tabla de flujos alternativos de CU-08: status y `code` → mensaje y efecto. Se decide por el status y el `code`,
 * nunca por el `detail` (DPA-04). Un `code` desconocido usa el mensaje común según el status.
 */
fun phoneSubmitFailure(error: ApiError): PhoneFailure = when (error) {
    is ApiError.CouldNotConnect -> PhoneFailure(
        "No se pudo conectar con el servicio de turnos. El teléfono no se envió. Escribilo de nuevo",
        PhoneFailureEffect.RESUME,
    )
    // Sin respuesta, o una respuesta que no se puede leer: no sabemos si llegó (DPA-07). Reenviar es seguro.
    is ApiError.NoResponse, is ApiError.Unreadable ->
        PhoneFailure("No sabemos si llegó. Escribilo de nuevo para reenviarlo", PhoneFailureEffect.RESUME)
    is ApiError.Http -> httpPhoneFailure(error)
}

private fun httpPhoneFailure(error: ApiError.Http): PhoneFailure = when {
    error.status == 401 -> PhoneFailure(null, PhoneFailureEffect.SESSION_ENDED)
    error.status == 400 && (error.code == "INVALID_PHONE_NUMBER" || error.code == "VALIDATION_ERROR") ->
        PhoneFailure(INVALID_PHONE_TEXT, PhoneFailureEffect.RESUME)
    error.status == 404 && error.code == "RESERVATION_PROCESS_NOT_FOUND" ->
        PhoneFailure(null, PhoneFailureEffect.NOT_FOUND)
    error.status == 409 && error.code == "PHONE_NOT_REQUESTED" ->
        PhoneFailure("Todavía no se pidió el teléfono", PhoneFailureEffect.RESUME)
    error.status == 409 && error.code == "PHONE_ALREADY_SUBMITTED" ->
        PhoneFailure("El teléfono ya se envió. Esperando la confirmación...", PhoneFailureEffect.RESUME)
    // El estado que trae `processStatus` no se usa: la relectura trae el proceso entero (DPA-12).
    error.status == 409 && error.code == "RESERVATION_PROCESS_CLOSED" -> PhoneFailure(null, PhoneFailureEffect.REREAD)
    error.status == 409 && error.code == "RESERVATION_EXPIRED" -> PhoneFailure(null, PhoneFailureEffect.DEADLINE_PASSED)
    error.status == 503 && error.code == "PHONE_SUBMISSION_UNCONFIRMED" ->
        PhoneFailure("No se pudo confirmar el envío. Escribilo de nuevo para reenviarlo", PhoneFailureEffect.RESUME)
    error.status == 500 && error.code == "INTERNAL_ERROR" ->
        PhoneFailure(
            "El teléfono se envió, pero hubo un error al registrarlo. Esperá el resultado",
            PhoneFailureEffect.RESUME,
        )
    else -> PhoneFailure(commonErrorMessage(error), PhoneFailureEffect.RESUME)
}
