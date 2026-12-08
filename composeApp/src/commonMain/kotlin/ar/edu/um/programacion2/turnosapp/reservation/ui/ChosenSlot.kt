package ar.edu.um.programacion2.turnosapp.reservation.ui

import cafe.adriel.voyager.core.lifecycle.JavaSerializable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * El turno elegido en la disponibilidad, con lo que muestra el resumen de la reserva (CU-06). Viaja como parámetro de
 * `ConfirmReservationScreen`: Voyager guarda las pantallas en el estado de Android para restaurarlas, así que tiene que
 * ser serializable (`JavaSerializable` es `java.io.Serializable` en Android; `LocalDate` y `LocalTime` también lo son).
 */
data class ChosenSlot(
    val professionalId: Long,
    val professionalName: String,
    val categoryName: String,
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
) : JavaSerializable
