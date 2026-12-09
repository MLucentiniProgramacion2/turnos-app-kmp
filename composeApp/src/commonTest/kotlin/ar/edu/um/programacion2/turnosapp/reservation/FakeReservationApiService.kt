@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation

import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Availability
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcessPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.time.ExperimentalTime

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

    /** Las respuestas de reservar, en orden; si se vacía, un proceso con el id `process-1`. */
    val startResponses = ArrayDeque<ApiResult<ReservationProcess>>()

    /** Cada pedido de reserva: profesional, fecha y hora de inicio. */
    val startRequests = mutableListOf<Triple<Long, LocalDate, LocalTime>>()

    /** Como [availabilityGate], para reservar. */
    var startGate: CompletableDeferred<Unit>? = null

    override suspend fun startReservation(
        professionalId: Long,
        date: LocalDate,
        startTime: LocalTime,
    ): ApiResult<ReservationProcess> {
        startRequests += Triple(professionalId, date, startTime)
        val gate = startGate
        startGate = null
        val result = startResponses.removeFirstOrNull() ?: ApiResult.Success(reservationProcess())
        gate?.await()
        return result
    }

    /** Las respuestas del estado del proceso, en orden; si se vacía, [defaultProcess]. */
    val processResponses = ArrayDeque<ApiResult<ReservationProcess>>()
    var defaultProcess: () -> ApiResult<ReservationProcess> = { ApiResult.Success(reservationProcess()) }

    /** Para anotar cuándo llegó cada consulta: el test le pasa el tiempo virtual. */
    var now: () -> Long = { 0L }

    /** El tiempo virtual (en ms) de cada consulta del estado. */
    val processRequestTimes = mutableListOf<Long>()

    /** Como [availabilityGate], para el estado del proceso: deja una consulta en curso. */
    var processGate: CompletableDeferred<Unit>? = null

    override suspend fun process(processId: String): ApiResult<ReservationProcess> {
        processRequestTimes += now()
        val gate = processGate
        processGate = null
        val result = processResponses.removeFirstOrNull() ?: defaultProcess()
        gate?.await()
        return result
    }

    /** Las respuestas del envío del teléfono, en orden; si se vacía, el proceso en `PHONE_SUBMITTED`. */
    val phoneResponses = ArrayDeque<ApiResult<ReservationProcess>>()

    /** Cada teléfono recibido, tal como llegó. */
    val phoneRequests = mutableListOf<String>()

    /** Como [availabilityGate], para el envío del teléfono. */
    var phoneGate: CompletableDeferred<Unit>? = null

    override suspend fun submitPhone(processId: String, phoneNumber: String): ApiResult<ReservationProcess> {
        phoneRequests += phoneNumber
        val gate = phoneGate
        phoneGate = null
        val result = phoneResponses.removeFirstOrNull()
            ?: ApiResult.Success(reservationProcess(status = ProcessStatus.PHONE_SUBMITTED))
        gate?.await()
        return result
    }

    /** Las respuestas de Mis reservas, en orden; si se vacía, [defaultMyReservations]. */
    val myReservationsResponses = ArrayDeque<ApiResult<ReservationProcessPage>>()
    var defaultMyReservations: () -> ApiResult<ReservationProcessPage> = {
        ApiResult.Success(processPage(page = 0, totalPages = 1, ids = listOf("p1")))
    }

    /** Cada pedido de Mis reservas: los estados que se mandaron y la página. */
    val myReservationsRequests = mutableListOf<Pair<List<ProcessStatus>, Int>>()

    /** Como [availabilityGate], para Mis reservas: deja un pedido en curso. */
    var myReservationsGate: CompletableDeferred<Unit>? = null

    override suspend fun myReservations(statuses: List<ProcessStatus>, page: Int, size: Int): ApiResult<ReservationProcessPage> {
        myReservationsRequests += statuses to page
        val gate = myReservationsGate
        myReservationsGate = null
        // La respuesta se elige al empezar, en el orden de los pedidos, no al terminar.
        val result = myReservationsResponses.removeFirstOrNull() ?: defaultMyReservations()
        gate?.await()
        return result
    }

    /** Las respuestas de cancelar, en orden; si se vacía, el proceso en `CANCELLED`. */
    val cancelResponses = ArrayDeque<ApiResult<ReservationProcess>>()

    /** Cada motivo recibido, tal como llegó al servicio (el recorte lo hace la implementación Ktor). */
    val cancelRequests = mutableListOf<String?>()

    /** Como [availabilityGate], para cancelar. */
    var cancelGate: CompletableDeferred<Unit>? = null

    override suspend fun cancel(processId: String, reason: String?): ApiResult<ReservationProcess> {
        cancelRequests += reason
        val gate = cancelGate
        cancelGate = null
        val result = cancelResponses.removeFirstOrNull()
            ?: ApiResult.Success(reservationProcess(status = ProcessStatus.CANCELLED))
        gate?.await()
        return result
    }
}

/** Una página de Mis reservas con los procesos [ids] (en ese orden), en [status]. */
fun processPage(
    page: Int,
    totalPages: Int,
    ids: List<String>,
    catedraUpToDate: Boolean = true,
    status: ProcessStatus = ProcessStatus.CONFIRMED,
) = ReservationProcessPage(
    page = page,
    size = 20,
    totalElements = ids.size.toLong(),
    totalPages = totalPages,
    catedraUpToDate = catedraUpToDate,
    processes = ids.map { reservationProcess(id = it, status = status) },
)
