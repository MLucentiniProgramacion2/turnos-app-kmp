@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.network.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Cuerpo de `POST /api/reservation-processes` (CU-04 de turnos). [startTime] va como `HH:mm` (DPA-09): turnos acepta
 * `HH:mm:ss` solo con los segundos en cero. No lleva ningún dato del usuario: el dueño sale del token.
 */
@Serializable
data class StartReservationRequest(
    val professionalId: Long,
    val date: LocalDate,
    val startTime: String,
)

/**
 * El cuerpo de `POST /api/reservation-processes/{id}/phone` (CU-08): el teléfono tal como lo escribió el usuario. Es un
 * dato personal (DPA-10): [toString] no lo muestra.
 */
@Serializable
data class SubmitPhoneRequest(val phoneNumber: String) {
    override fun toString(): String = "SubmitPhoneRequest(phoneNumber=***)"
}

/**
 * El cuerpo de `POST /api/reservation-processes/{id}/cancel` (CU-10): el motivo, ya sin los espacios de los extremos.
 * Solo se manda si queda algo; si no, el pedido va sin cuerpo. Es un dato personal (DPA-10): [toString] no lo muestra.
 */
@Serializable
data class CancelReservationRequest(val reason: String) {
    override fun toString(): String = "CancelReservationRequest(reason=***)"
}

/**
 * Un proceso de reserva de turnos ("El proceso de reserva" en `api-rest.md` de turnos): lo devuelven reservar (CU-06),
 * el estado (CU-07) y el teléfono (CU-08). Los bloques que no corresponden al estado no vienen. No trae el teléfono ni
 * los nombres del paciente: no hay nada que ocultar en su `toString()`.
 */
@Serializable
data class ReservationProcess(
    val id: String,
    val status: ProcessStatus = ProcessStatus.UNKNOWN,
    /** Hasta cuándo se puede completar, según la cátedra. Viene desde que hay hold; con 6 o 9 decimales. */
    val expiresAt: Instant? = null,
    val appointment: Appointment,
    val professional: ProcessProfessional,
    val phoneRequest: PhoneRequest? = null,
    val rejection: PhoneRejection? = null,
    val confirmation: Confirmation? = null,
    val cancellation: Cancellation? = null,
    val closing: Closing? = null,
)

/**
 * Respuesta de `GET /api/reservation-processes` (CU-09; `ReservationProcessPageResponse` de turnos): una página de
 * procesos propios, ordenada por fecha y hora del turno de la más nueva a la más vieja. Una página fuera de rango viene
 * vacía con los totales. [catedraUpToDate] es `false` si turnos tenía que preguntarle a la cátedra y no pudo: los
 * procesos vienen con el estado local (DPT-23). Cada proceso tiene el mismo formato que en CU-06 a CU-08.
 */
@Serializable
data class ReservationProcessPage(
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val catedraUpToDate: Boolean,
    val processes: List<ReservationProcess>,
)

/** Los estados del proceso. [UNKNOWN] es uno que la app no conoce: se trata como intermedio (DPA-04, CU-07 3h). */
@Serializable
enum class ProcessStatus {
    CREATING_HOLD,
    HOLD_CREATED,
    WAITING_FOR_PHONE_REQUEST,
    PHONE_REQUESTED,
    PHONE_SUBMITTED,
    PHONE_REJECTED,
    CONFIRMED,
    CANCELLED,
    EXPIRED,
    INVALID,
    FAILED,
    UNKNOWN,
    ;

    /** `CONFIRMED` y los cuatro finales: no cambian más por sí solos, así que no hay nada que seguir consultando. */
    val isSettled: Boolean
        get() = this == CONFIRMED || this == CANCELLED || this == EXPIRED || this == INVALID || this == FAILED
}

@Serializable
data class Appointment(
    val professionalId: Long,
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
)

/** Los datos del profesional al iniciar la reserva, solo para mostrar. */
@Serializable
data class ProcessProfessional(
    val firstName: String,
    val lastName: String,
    val categoryName: String,
    val slotDurationMinutes: Int? = null,
)

/** La cátedra pidió el teléfono; [message] es su texto, si lo mandó. */
@Serializable
data class PhoneRequest(val message: String? = null)

/** El último rechazo del teléfono: [reason] es un código y [message] el texto de la cátedra. */
@Serializable
data class PhoneRejection(val reason: String? = null, val message: String? = null)

@Serializable
data class Confirmation(val confirmedAt: Instant? = null)

/** [reason] es el motivo que escribió el usuario: no va a un log ni a un `toString()` (DPA-10). */
@Serializable
data class Cancellation(val reason: String? = null, val cancelledAt: Instant? = null) {
    override fun toString(): String =
        "Cancellation(reason=${if (reason == null) "null" else "***"}, cancelledAt=$cancelledAt)"
}

/** [reason] es un código, no un texto para mostrar. `message` no se declara: hoy no viene y la app no lo usaría. */
@Serializable
data class Closing(val reason: String? = null)
