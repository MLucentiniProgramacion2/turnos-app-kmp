package ar.edu.um.programacion2.turnosapp.reservation

import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Availability
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate

/**
 * Un [ReservationApiService] falso para probar los ViewModels: devuelve lo que se le indica y anota lo que recibió.
 * Las respuestas de la disponibilidad salen de [availabilityResponses] en orden; si se vacía, [defaultAvailability]
 * calcula una semana sin turnos para el rango pedido.
 */
class FakeReservationApiService : ReservationApiService {
    val availabilityResponses = ArrayDeque<ApiResult<Availability>>()
    var defaultAvailability: (LocalDate, LocalDate) -> ApiResult<Availability> = { from, to ->
        ApiResult.Success(availability(from, days = (to.toEpochDays() - from.toEpochDays() + 1).toInt()))
    }

    /** Cada pedido de disponibilidad: profesional, desde y hasta. */
    val availabilityRequests = mutableListOf<Triple<Long, LocalDate, LocalDate>>()

    /**
     * Si no es `null`, el próximo pedido espera a que el test la complete: queda en curso. Cada pedido toma la compuerta
     * que había al empezar.
     */
    var availabilityGate: CompletableDeferred<Unit>? = null

    override suspend fun availability(professionalId: Long, from: LocalDate, to: LocalDate): ApiResult<Availability> {
        availabilityRequests += Triple(professionalId, from, to)
        val gate = availabilityGate
        availabilityGate = null
        val result = availabilityResponses.removeFirstOrNull() ?: defaultAvailability(from, to)
        gate?.await()
        return result
    }
}
