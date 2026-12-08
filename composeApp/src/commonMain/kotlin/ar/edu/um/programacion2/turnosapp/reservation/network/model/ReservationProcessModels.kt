package ar.edu.um.programacion2.turnosapp.reservation.network.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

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
 * Un proceso de reserva de turnos ("El proceso de reserva" en `api-rest.md` de turnos). Por ahora solo el [id], que es
 * lo único que usa CU-06 para abrir la pantalla del proceso; el resto de los campos llega con CU-07 (las claves que el
 * DTO no declara se ignoran).
 */
@Serializable
data class ReservationProcess(
    val id: String,
)
