package ar.edu.um.programacion2.turnosapp.reservation.network.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable

/**
 * Respuesta de `GET /api/professionals/{id}/availability` (`AvailabilityResponse` de turnos, CU-03 de turnos). [days]
 * trae todos los días del rango, en orden, también los que no tienen turnos. [timeZone] es la zona de atención: las
 * fechas y horas son locales de esa zona.
 */
@Serializable
data class Availability(
    val professional: AvailabilityProfessional,
    val from: LocalDate,
    val to: LocalDate,
    val timeZone: String,
    val days: List<AvailabilityDay>,
)

/** El profesional como lo informa turnos (`AvailabilityResponse.Professional`). */
@Serializable
data class AvailabilityProfessional(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val category: AvailabilityCategory,
)

/** La categoría como la informa el catálogo; que esté deshabilitada no cambia los turnos. */
@Serializable
data class AvailabilityCategory(
    val id: Long,
    val name: String,
    val enabled: Boolean,
)

/**
 * Un día del rango (`AvailabilityResponse.Day`). La app decide por [status], no por si [slots] está vacío (DPA-13).
 * Un estado que la app no conoce cae en [DayStatus.UNKNOWN] (`coerceInputValues` del `Json`), sin romper la lectura del
 * resto de la respuesta.
 */
@Serializable
data class AvailabilityDay(
    val date: LocalDate,
    val status: DayStatus = DayStatus.UNKNOWN,
    val slots: List<Slot> = emptyList(),
)

/**
 * Un turno libre (`AvailabilityResponse.Slot`). Turnos manda las horas como `HH:mm:ss`; `LocalTime` también acepta
 * `HH:mm` (contrato §4, DPA-09).
 */
@Serializable
data class Slot(
    val startTime: LocalTime,
    val endTime: LocalTime,
)

/** Por qué un día tiene o no tiene turnos (`DayStatus` de turnos, DPT-25). Solo [AVAILABLE] trae turnos. */
@Serializable
enum class DayStatus {
    NO_SCHEDULE,
    DAY_OVER,
    FULLY_BOOKED,
    AVAILABLE,

    /** Un estado que turnos sumó y la app no conoce: muestra el texto neutro (DPA-13). */
    UNKNOWN,
}
