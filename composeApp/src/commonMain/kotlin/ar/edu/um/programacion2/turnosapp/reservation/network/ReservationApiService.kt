package ar.edu.um.programacion2.turnosapp.reservation.network

import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.network.Timeouts
import ar.edu.um.programacion2.turnosapp.core.network.requestTimeout
import ar.edu.um.programacion2.turnosapp.core.time.formatTime
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Availability
import ar.edu.um.programacion2.turnosapp.reservation.network.model.CancelReservationRequest
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcessPage
import ar.edu.um.programacion2.turnosapp.reservation.network.model.StartReservationRequest
import ar.edu.um.programacion2.turnosapp.reservation.network.model.SubmitPhoneRequest
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Disponibilidad y procesos de reserva en el servicio de turnos (CU-05 a CU-10 de la app). */
interface ReservationApiService {
    /** `GET /api/professionals/{professionalId}/availability?from=&to=`, con las fechas como `yyyy-MM-dd` (CU-05). */
    suspend fun availability(professionalId: Long, from: LocalDate, to: LocalDate): ApiResult<Availability>

    /**
     * `POST /api/reservation-processes` (CU-06): inicia la reserva del turno, con la hora como `HH:mm`. El `202` (proceso
     * nuevo) y el `200` (ya había uno para ese mismo turno, DPT-17) devuelven lo mismo: el proceso.
     */
    suspend fun startReservation(professionalId: Long, date: LocalDate, startTime: LocalTime): ApiResult<ReservationProcess>

    /** `GET /api/reservation-processes/{id}` (CU-07): lee lo guardado en turnos, sin modificar nada. */
    suspend fun process(processId: String): ApiResult<ReservationProcess>

    /**
     * `POST /api/reservation-processes/{id}/phone` (CU-08): manda el teléfono tal como lo escribió el usuario (la
     * normalización que vale es la de turnos). El `202` devuelve el proceso.
     */
    suspend fun submitPhone(processId: String, phoneNumber: String): ApiResult<ReservationProcess>

    /**
     * `GET /api/reservation-processes` (CU-09): los procesos del usuario del token, de a [size] desde la página [page]
     * (desde 0). Cada estado de [statuses] va en su propio parámetro `status` (repetido); sin ninguno, todos.
     */
    suspend fun myReservations(
        statuses: List<ProcessStatus>,
        page: Int,
        size: Int = PAGE_SIZE,
    ): ApiResult<ReservationProcessPage>

    /**
     * CU-10: cancela una reserva confirmada propia. El motivo viaja sin los espacios de los extremos; si es `null` o
     * queda vacío, el pedido va sin cuerpo (turnos acepta las dos formas). `200` es idempotente: algo ya cancelado
     * devuelve su estado.
     */
    suspend fun cancel(processId: String, reason: String?): ApiResult<ReservationProcess>

    companion object {
        /** De a 20, como el valor por defecto de turnos (DPA-14). */
        const val PAGE_SIZE = 20
    }
}

/**
 * Todos los pedidos son autenticados: no llevan la marca `publicRequest()`, así que el token lo agrega `BearerAuth` y
 * un 401 cierra la sesión (lo hace `ApiCaller`).
 */
class KtorReservationApiService(
    private val client: HttpClient,
    private val caller: ApiCaller,
    private val baseUrl: String,
) : ReservationApiService {

    override suspend fun availability(professionalId: Long, from: LocalDate, to: LocalDate): ApiResult<Availability> =
        caller.safeCall(
            service = Service.TURNOS,
            request = {
                client.get("$baseUrl/api/professionals/$professionalId/availability") {
                    requestTimeout(Timeouts.AVAILABILITY)
                    // LocalDate.toString() es ISO-8601: yyyy-MM-dd, el formato del contrato (§4).
                    parameter("from", from.toString())
                    parameter("to", to.toString())
                }
            },
            read = { it.body<Availability>() },
        )

    override suspend fun startReservation(
        professionalId: Long,
        date: LocalDate,
        startTime: LocalTime,
    ): ApiResult<ReservationProcess> =
        caller.safeCall(
            service = Service.TURNOS,
            request = {
                client.post("$baseUrl/api/reservation-processes") {
                    requestTimeout(Timeouts.START_RESERVATION)
                    contentType(ContentType.Application.Json)
                    setBody(StartReservationRequest(professionalId, date, formatTime(startTime)))
                }
            },
            read = { it.body<ReservationProcess>() },
        )

    override suspend fun process(processId: String): ApiResult<ReservationProcess> =
        caller.safeCall(
            service = Service.TURNOS,
            request = {
                client.get("$baseUrl/api/reservation-processes/$processId") {
                    requestTimeout(Timeouts.PROCESS)
                }
            },
            read = { it.body<ReservationProcess>() },
        )

    override suspend fun submitPhone(processId: String, phoneNumber: String): ApiResult<ReservationProcess> =
        caller.safeCall(
            service = Service.TURNOS,
            request = {
                client.post("$baseUrl/api/reservation-processes/$processId/phone") {
                    requestTimeout(Timeouts.PHONE)
                    contentType(ContentType.Application.Json)
                    setBody(SubmitPhoneRequest(phoneNumber))
                }
            },
            read = { it.body<ReservationProcess>() },
        )

    override suspend fun myReservations(
        statuses: List<ProcessStatus>,
        page: Int,
        size: Int,
    ): ApiResult<ReservationProcessPage> =
        caller.safeCall(
            service = Service.TURNOS,
            request = {
                client.get("$baseUrl/api/reservation-processes") {
                    requestTimeout(Timeouts.MY_RESERVATIONS)
                    // Un parámetro por estado (status=A&status=B), no "A,B": turnos acepta las dos formas (medido en el
                    // issue #11), y así no depende de cómo se codifica la coma.
                    statuses.forEach { parameter("status", it.name) }
                    parameter("page", page)
                    parameter("size", size)
                }
            },
            read = { it.body<ReservationProcessPage>() },
        )

    override suspend fun cancel(processId: String, reason: String?): ApiResult<ReservationProcess> {
        val trimmed = reason?.trim()?.takeIf { it.isNotEmpty() }
        return caller.safeCall(
            service = Service.TURNOS,
            request = {
                client.post("$baseUrl/api/reservation-processes/$processId/cancel") {
                    requestTimeout(Timeouts.CANCEL)
                    if (trimmed != null) {
                        contentType(ContentType.Application.Json)
                        setBody(CancelReservationRequest(trimmed))
                    }
                }
            },
            read = { it.body<ReservationProcess>() },
        )
    }
}
