@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.network

import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.network.Timeouts
import ar.edu.um.programacion2.turnosapp.core.network.createHttpClient
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import ar.edu.um.programacion2.turnosapp.reservation.REAL_AVAILABILITY_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_CANCELLED_PROCESS_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_CANCEL_NOT_CANCELLABLE_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_MY_RESERVATIONS_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_MY_RESERVATIONS_INVALID_STATUS_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_MY_RESERVATIONS_OUT_OF_RANGE_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_MY_RESERVATIONS_SMALL_PAGE_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_PROCESS_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_PROCESS_CLOSED_BODY
import ar.edu.um.programacion2.turnosapp.reservation.REAL_RESERVATION_IN_PROGRESS_BODY
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.CancelReservationRequest
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.SubmitPhoneRequest
import ar.edu.um.programacion2.turnosapp.reservation.ui.ReservationFilter
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class ReservationApiServiceTest {

    private val store = SessionStore().apply { save("token-1") }
    private val logs = mutableListOf<String>()
    private val requests = mutableListOf<HttpRequestData>()
    private var handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = {
        respond(REAL_AVAILABILITY_BODY, HttpStatusCode.OK, jsonHeaders)
    }
    private val api = KtorReservationApiService(
        client = createHttpClient(
            MockEngine { request ->
                requests += request
                handler(request)
            },
            tokenProvider = { store.token },
        ),
        caller = ApiCaller(logger = { logs += it }, sessionStore = store),
        baseUrl = "http://10.0.2.2:8080",
    )

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private val problemHeaders = headersOf(HttpHeaders.ContentType, "application/problem+json")

    private val from = LocalDate(2026, 12, 7)
    private val to = LocalDate(2026, 12, 13)

    @Test
    fun availabilityAsksForTheRangeWithIsoDatesTheTokenAndItsTimeout() = runTest {
        api.availability(professionalId = 202, from = from, to = to)

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/api/professionals/202/availability", request.url.encodedPath)
        assertEquals("2026-12-07", request.url.parameters["from"])
        assertEquals("2026-12-13", request.url.parameters["to"])
        assertEquals(2, request.url.parameters.names().size)
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(
            Timeouts.AVAILABILITY.inWholeMilliseconds,
            request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
        )
    }

    @Test
    fun theRealResponseIsReadWithEveryDayItsStatusAndItsSlots() = runTest {
        val availability = (api.availability(202, from, to) as ApiResult.Success).value

        assertEquals(202, availability.professional.id)
        assertEquals("Martin", availability.professional.firstName)
        assertEquals("Cardiologia", availability.professional.category.name)
        assertEquals("America/Argentina/Mendoza", availability.timeZone)
        assertEquals(from, availability.from)
        assertEquals(to, availability.to)
        assertEquals((7..13).map { LocalDate(2026, 12, it) }, availability.days.map { it.date })
        assertEquals(
            listOf(
                DayStatus.NO_SCHEDULE, DayStatus.AVAILABLE, DayStatus.NO_SCHEDULE, DayStatus.AVAILABLE,
                DayStatus.NO_SCHEDULE, DayStatus.NO_SCHEDULE, DayStatus.NO_SCHEDULE,
            ),
            availability.days.map { it.status },
        )
        val tuesday = availability.days[1].slots
        assertEquals(6, tuesday.size)
        assertEquals(LocalTime(11, 30), tuesday.first().startTime)
        assertEquals(LocalTime(12, 0), tuesday.first().endTime)
        assertEquals(4, availability.days[3].slots.size)
    }

    @Test
    fun everyDayStatusIsReadAndAnUnknownOneFallsInUnknownWithoutBreakingTheRest() = runTest {
        handler = {
            respond(
                weekWithStatuses("NO_SCHEDULE", "DAY_OVER", "FULLY_BOOKED", "AVAILABLE", "ON_VACATION", "NO_SCHEDULE", "AVAILABLE"),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        val availability = (api.availability(202, from, to) as ApiResult.Success).value

        assertEquals(
            listOf(
                DayStatus.NO_SCHEDULE, DayStatus.DAY_OVER, DayStatus.FULLY_BOOKED, DayStatus.AVAILABLE,
                DayStatus.UNKNOWN, DayStatus.NO_SCHEDULE, DayStatus.AVAILABLE,
            ),
            availability.days.map { it.status },
        )
        assertEquals(1, availability.days[3].slots.size)
        assertEquals(1, availability.days[6].slots.size)
    }

    @Test
    fun hoursAreAcceptedWithAndWithoutSeconds() = runTest {
        handler = {
            respond(
                REAL_AVAILABILITY_BODY
                    .replace("\"11:30:00\"", "\"11:30\"")
                    .replace("\"12:00:00\"", "\"12:00\""),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        val slot = (api.availability(202, from, to) as ApiResult.Success).value.days[1].slots.first()

        assertEquals(LocalTime(11, 30), slot.startTime)
        assertEquals(LocalTime(12, 0), slot.endTime)
    }

    @Test
    fun aProblemWithCodeKeepsTheStatusTheCodeAndRetryAfter() = runTest {
        val cases = listOf(
            Triple(HttpStatusCode.BadRequest, "INVALID_DATE_RANGE", null),
            Triple(HttpStatusCode.BadRequest, "PROFESSIONAL_DISABLED", null),
            Triple(HttpStatusCode.NotFound, "PROFESSIONAL_NOT_FOUND", null),
            Triple(HttpStatusCode.ServiceUnavailable, "CATALOG_UNAVAILABLE", "30"),
            Triple(HttpStatusCode.ServiceUnavailable, "CATEDRA_UNAVAILABLE", null),
        )
        for ((status, code, retryAfter) in cases) {
            handler = {
                val headers = if (retryAfter == null) problemHeaders
                else headersOf(HttpHeaders.ContentType to listOf("application/problem+json"), HttpHeaders.RetryAfter to listOf(retryAfter))
                respond("""{"status":${status.value},"code":"$code","detail":"x"}""", status, headers)
            }

            val error = assertIs<ApiError.Http>((api.availability(202, from, to) as ApiResult.Failure).error)

            assertEquals(Service.TURNOS, error.service)
            assertEquals(status.value, error.status)
            assertEquals(code, error.code)
            assertEquals(retryAfter?.toLong(), error.retryAfterSeconds)
        }
    }

    @Test
    fun aRealInvalidDateRangeBodyIsRead() = runTest {
        // Medido con curl -i, con from = ayer (issue #9).
        handler = {
            respond(
                """{"detail":"No se pueden consultar fechas pasadas","instance":"/api/professionals/202/availability","status":400,"title":"Bad Request","type":"https://www.jhipster.tech/problem/problem-with-message","code":"INVALID_DATE_RANGE","message":"error.http.400","path":"/api/professionals/202/availability"}""",
                HttpStatusCode.BadRequest,
                problemHeaders,
            )
        }

        val error = assertIs<ApiError.Http>((api.availability(202, from, to) as ApiResult.Failure).error)

        assertEquals(400, error.status)
        assertEquals("INVALID_DATE_RANGE", error.code)
    }

    @Test
    fun a401WithoutBodyExpiresTheSessionThatSentIt() = runTest {
        handler = { respond("", HttpStatusCode.Unauthorized) }

        val error = assertIs<ApiError.Http>((api.availability(202, from, to) as ApiResult.Failure).error)

        assertEquals(401, error.status)
        assertNull(error.code)
        assertNull(store.session.value)
    }

    @Test
    fun anExpiredTimeoutIsNoResponseAndARefusedConnectionIsCouldNotConnect() = runTest {
        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8080", Timeouts.AVAILABILITY.inWholeMilliseconds) }
        assertEquals(ApiError.NoResponse(Service.TURNOS), (api.availability(202, from, to) as ApiResult.Failure).error)

        handler = { throw ConnectTimeoutException("connect timeout") }
        assertEquals(ApiError.CouldNotConnect(Service.TURNOS), (api.availability(202, from, to) as ApiResult.Failure).error)
    }

    private val appointmentDate = LocalDate(2027, 1, 12)

    @Test
    fun startReservationPostsTheSlotWithTheHourAsHhMmTheTokenAndItsTimeout() = runTest {
        handler = { respond(REAL_PROCESS_BODY, HttpStatusCode.Accepted, jsonHeaders) }

        // La hora del turno llega del DTO con segundos (11:30:00); a turnos va como HH:mm (DPA-09).
        api.startReservation(professionalId = 202, date = appointmentDate, startTime = LocalTime(11, 30, 0))

        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/reservation-processes", request.url.encodedPath)
        assertEquals("application/json", request.body.contentType?.withoutParameters()?.toString())
        assertEquals(
            Json.parseToJsonElement("""{"professionalId":202,"date":"2027-01-12","startTime":"11:30"}""").jsonObject,
            Json.parseToJsonElement((request.body as TextContent).text).jsonObject,
        )
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(
            Timeouts.START_RESERVATION.inWholeMilliseconds,
            request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
        )
    }

    @Test
    fun a202AndA200BothGiveTheProcess() = runTest {
        for (status in listOf(HttpStatusCode.Accepted, HttpStatusCode.OK)) {
            handler = { respond(REAL_PROCESS_BODY, status, jsonHeaders) }

            val process = (api.startReservation(202, appointmentDate, LocalTime(11, 30)) as ApiResult.Success).value

            assertEquals("456b65d7-1cd2-4656-88da-c82af6e05d9c", process.id)
        }
    }

    @Test
    fun aReservationInProgressKeepsTheProcessIdOfTheOtherProcess() = runTest {
        handler = { respond(REAL_RESERVATION_IN_PROGRESS_BODY, HttpStatusCode.Conflict, problemHeaders) }

        val error = assertIs<ApiError.Http>((api.startReservation(202, appointmentDate, LocalTime(11, 30)) as ApiResult.Failure).error)

        assertEquals(409, error.status)
        assertEquals("RESERVATION_IN_PROGRESS", error.code)
        assertEquals("f5016787-92d1-4e59-bd15-aa865d2014c0", error.stringProperty("processId"))
    }

    @Test
    fun startReservationWithoutAnswerIsNoResponseAndWithoutConnectionIsCouldNotConnect() = runTest {
        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8080", Timeouts.START_RESERVATION.inWholeMilliseconds) }
        assertEquals(
            ApiError.NoResponse(Service.TURNOS),
            (api.startReservation(202, appointmentDate, LocalTime(11, 30)) as ApiResult.Failure).error,
        )

        handler = { throw ConnectTimeoutException("connect timeout") }
        assertEquals(
            ApiError.CouldNotConnect(Service.TURNOS),
            (api.startReservation(202, appointmentDate, LocalTime(11, 30)) as ApiResult.Failure).error,
        )
    }

    @Test
    fun processAsksForTheIdWithTheTokenAndItsTimeout() = runTest {
        handler = { respond(REAL_PROCESS_BODY, HttpStatusCode.OK, jsonHeaders) }

        api.process("456b65d7-1cd2-4656-88da-c82af6e05d9c")

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/api/reservation-processes/456b65d7-1cd2-4656-88da-c82af6e05d9c", request.url.encodedPath)
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(
            Timeouts.PROCESS.inWholeMilliseconds,
            request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
        )
    }

    @Test
    fun theRealProcessIsReadWithItsStatusExpiresAtAppointmentAndClosing() = runTest {
        handler = { respond(REAL_PROCESS_BODY, HttpStatusCode.OK, jsonHeaders) }

        val process = (api.process("456b65d7-1cd2-4656-88da-c82af6e05d9c") as ApiResult.Success).value

        assertEquals(ProcessStatus.EXPIRED, process.status)
        assertEquals(Instant.parse("2026-11-17T16:09:38.401490Z"), process.expiresAt)
        assertEquals(LocalDate(2027, 1, 12), process.appointment.date)
        assertEquals(LocalTime(11, 30), process.appointment.startTime)
        assertEquals(LocalTime(12, 0), process.appointment.endTime)
        assertEquals("Rivas", process.professional.lastName)
        assertEquals("Cardiologia", process.professional.categoryName)
        assertEquals("FAILED_IN_CATEDRA", process.closing?.reason)
        assertNull(process.phoneRequest)
        assertNull(process.confirmation)
    }

    /** Medido en el issue #9: el expiresAt de reservar trae 9 decimales; el del GET, 6. Los dos son el mismo instante. */
    @Test
    fun expiresAtIsReadWithSixOrNineDecimalsAndAnUnknownStatusFallsInUnknown() = runTest {
        handler = {
            respond(
                REAL_PROCESS_BODY
                    .replace("2026-11-17T16:09:38.401490Z", "2026-12-08T03:50:59.656748268Z")
                    .replace("\"EXPIRED\"", "\"ON_HOLD_FOREVER\""),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        val process = (api.process("p") as ApiResult.Success).value

        assertEquals(Instant.parse("2026-12-08T03:50:59.656748268Z"), process.expiresAt)
        // Con 6 decimales (como lo devuelve el GET) es el mismo instante, salvo menos de un microsegundo.
        assertTrue(process.expiresAt!! - Instant.parse("2026-12-08T03:50:59.656748Z") < 1.microseconds)
        assertEquals(ProcessStatus.UNKNOWN, process.status)
    }

    @Test
    fun aRealNotFoundBodyKeepsItsCode() = runTest {
        // Medido con curl -i con un UUID que no existe (issue #9).
        handler = {
            respond(
                """{"detail":"El proceso de reserva no existe","instance":"/api/reservation-processes/00000000-0000-4000-8000-000000000000","status":404,"title":"Not Found","type":"https://www.jhipster.tech/problem/problem-with-message","code":"RESERVATION_PROCESS_NOT_FOUND","message":"error.http.404","path":"/api/reservation-processes/00000000-0000-4000-8000-000000000000"}""",
                HttpStatusCode.NotFound,
                problemHeaders,
            )
        }

        val error = assertIs<ApiError.Http>((api.process("00000000-0000-4000-8000-000000000000") as ApiResult.Failure).error)

        assertEquals(404, error.status)
        assertEquals("RESERVATION_PROCESS_NOT_FOUND", error.code)
    }

    @Test
    fun submitPhonePostsWhatWasWrittenWithTheTokenAndItsTimeout() = runTest {
        handler = { respond(REAL_PROCESS_BODY, HttpStatusCode.Accepted, jsonHeaders) }

        // Tal como lo escribió el usuario: la normalización que vale es la de turnos.
        val result = api.submitPhone("process-1", "+54 9 (261) 000-00.00")

        assertIs<ApiResult.Success<*>>(result)
        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/reservation-processes/process-1/phone", request.url.encodedPath)
        assertEquals("application/json", request.body.contentType?.withoutParameters()?.toString())
        assertEquals(
            Json.parseToJsonElement("""{"phoneNumber":"+54 9 (261) 000-00.00"}""").jsonObject,
            Json.parseToJsonElement((request.body as TextContent).text).jsonObject,
        )
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(Timeouts.PHONE.inWholeMilliseconds, request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis)
    }

    @Test
    fun theRealProcessClosedBodyKeepsItsCodeAndTheStatusIsTheHttpOne() = runTest {
        handler = { respond(REAL_PROCESS_CLOSED_BODY, HttpStatusCode.Conflict, problemHeaders) }

        val error = assertIs<ApiError.Http>((api.submitPhone("process-1", "0000000") as ApiResult.Failure).error)

        assertEquals(409, error.status)
        assertEquals("RESERVATION_PROCESS_CLOSED", error.code)
        assertEquals("EXPIRED", error.stringProperty("processStatus"))
    }

    @Test
    fun thePhoneNeverGoesToTheLogNorToToString() = runTest {
        handler = {
            respond(
                """{"status":400,"code":"INVALID_PHONE_NUMBER","detail":"El teléfono no tiene el formato que acepta la cátedra"}""",
                HttpStatusCode.BadRequest,
                problemHeaders,
            )
        }

        api.submitPhone("process-1", "2610000000")

        assertTrue(logs.isNotEmpty())
        assertTrue(logs.none { "2610000000" in it }, "$logs")
        assertEquals("SubmitPhoneRequest(phoneNumber=***)", SubmitPhoneRequest("2610000000").toString())
    }

    @Test
    fun submitPhoneWithoutAnswerIsNoResponseAndWithoutConnectionIsCouldNotConnect() = runTest {
        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8080", Timeouts.PHONE.inWholeMilliseconds) }
        assertEquals(ApiError.NoResponse(Service.TURNOS), (api.submitPhone("process-1", "0000000") as ApiResult.Failure).error)

        handler = { throw ConnectTimeoutException("connect timeout") }
        assertEquals(ApiError.CouldNotConnect(Service.TURNOS), (api.submitPhone("process-1", "0000000") as ApiResult.Failure).error)
    }

    @Test
    fun myReservationsRepeatsTheStatusParameterAndSendsPageSizeTheTokenAndItsTimeout() = runTest {
        handler = { respond(REAL_MY_RESERVATIONS_BODY, HttpStatusCode.OK, jsonHeaders) }

        api.myReservations(ReservationFilter.FINISHED.statuses, page = 1)

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/api/reservation-processes", request.url.encodedPath)
        // Un parámetro por estado, nunca la coma (decisión del issue #11).
        assertEquals(listOf("CANCELLED", "EXPIRED", "INVALID", "FAILED"), request.url.parameters.getAll("status"))
        assertTrue("," !in request.url.encodedQuery && "%2C" !in request.url.encodedQuery, request.url.encodedQuery)
        assertEquals("1", request.url.parameters["page"])
        assertEquals("20", request.url.parameters["size"])
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(
            Timeouts.MY_RESERVATIONS.inWholeMilliseconds,
            request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
        )
    }

    @Test
    fun allReservationsSendNoStatus() = runTest {
        handler = { respond(REAL_MY_RESERVATIONS_BODY, HttpStatusCode.OK, jsonHeaders) }

        api.myReservations(ReservationFilter.ALL.statuses, page = 0)

        val parameters = requests.single().url.parameters
        assertNull(parameters.getAll("status"))
        assertEquals(setOf("page", "size"), parameters.names())
    }

    @Test
    fun theRealPageIsReadWithItsTotalsTheCatedraFlagAndEveryProcess() = runTest {
        handler = { respond(REAL_MY_RESERVATIONS_BODY, HttpStatusCode.OK, jsonHeaders) }

        val page = (api.myReservations(emptyList(), 0) as ApiResult.Success).value

        assertEquals(0, page.page)
        assertEquals(20, page.size)
        assertEquals(6L, page.totalElements)
        assertEquals(1, page.totalPages)
        assertTrue(page.catedraUpToDate)
        assertEquals(
            listOf("50b20ddf", "f5016787", "9bb8ae92", "d85a09f6", "1a340fad", "456b65d7"),
            page.processes.map { it.id.substringBefore('-') },
        )
        assertEquals(listOf(ProcessStatus.CONFIRMED) + List(5) { ProcessStatus.EXPIRED }, page.processes.map { it.status })
        val confirmed = page.processes.first()
        assertEquals(LocalDate(2027, 1, 26), confirmed.appointment.date)
        assertEquals(LocalTime(11, 30), confirmed.appointment.startTime)
        assertEquals("Rivas", confirmed.professional.lastName)
        assertEquals(Instant.parse("2026-12-08T05:26:46.912629Z"), confirmed.confirmation?.confirmedAt)
        assertEquals(
            List(4) { "HOLD_EXPIRED" } + "FAILED_IN_CATEDRA",
            page.processes.drop(1).map { it.closing?.reason },
        )
    }

    @Test
    fun theRealSmallAndOutOfRangePagesKeepTheirTotals() = runTest {
        handler = { respond(REAL_MY_RESERVATIONS_SMALL_PAGE_BODY, HttpStatusCode.OK, jsonHeaders) }
        val small = (api.myReservations(emptyList(), 0, size = 2) as ApiResult.Success).value
        assertEquals(3, small.totalPages)
        assertEquals(2, small.processes.size)

        handler = { respond(REAL_MY_RESERVATIONS_OUT_OF_RANGE_BODY, HttpStatusCode.OK, jsonHeaders) }
        val outOfRange = (api.myReservations(emptyList(), 5) as ApiResult.Success).value
        assertEquals(5, outOfRange.page)
        assertEquals(6L, outOfRange.totalElements)
        assertEquals(1, outOfRange.totalPages)
        assertTrue(outOfRange.processes.isEmpty())
    }

    @Test
    fun anUnknownStatusInTheListFallsInUnknownAndANotUpToDatePageIsRead() = runTest {
        handler = {
            respond(
                REAL_MY_RESERVATIONS_BODY
                    .replace("\"status\":\"CONFIRMED\"", "\"status\":\"ON_HOLD\"")
                    .replace("\"catedraUpToDate\":true", "\"catedraUpToDate\":false"),
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        val page = (api.myReservations(emptyList(), 0) as ApiResult.Success).value

        assertEquals(ProcessStatus.UNKNOWN, page.processes.first().status)
        assertEquals(6, page.processes.size)
        assertEquals(false, page.catedraUpToDate)
    }

    @Test
    fun theRealInvalidStatusBodyKeepsItsCodeAndItsFieldError() = runTest {
        handler = { respond(REAL_MY_RESERVATIONS_INVALID_STATUS_BODY, HttpStatusCode.BadRequest, problemHeaders) }

        val error = assertIs<ApiError.Http>((api.myReservations(emptyList(), 0) as ApiResult.Failure).error)

        assertEquals(400, error.status)
        assertEquals("VALIDATION_ERROR", error.code)
        val field = error.body?.get("fieldErrors").toString()
        assertTrue("\"field\":\"status\"" in field, field)
    }

    @Test
    fun myReservationsWithoutAnswerIsNoResponseAndWithoutConnectionIsCouldNotConnect() = runTest {
        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8080", Timeouts.MY_RESERVATIONS.inWholeMilliseconds) }
        assertEquals(ApiError.NoResponse(Service.TURNOS), (api.myReservations(emptyList(), 0) as ApiResult.Failure).error)

        handler = { throw ConnectTimeoutException("connect timeout") }
        assertEquals(ApiError.CouldNotConnect(Service.TURNOS), (api.myReservations(emptyList(), 0) as ApiResult.Failure).error)
    }

    @Test
    fun cancelSendsTheTrimmedReasonWithTheTokenAndItsTimeout() = runTest {
        handler = { respond(REAL_PROCESS_BODY, HttpStatusCode.OK, jsonHeaders) }

        // D4: sin los espacios de los extremos.
        api.cancel("process-1", "  motivo  ")

        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/api/reservation-processes/process-1/cancel", request.url.encodedPath)
        assertEquals("application/json", request.body.contentType?.withoutParameters()?.toString())
        assertEquals(
            Json.parseToJsonElement("""{"reason":"motivo"}""").jsonObject,
            Json.parseToJsonElement((request.body as TextContent).text).jsonObject,
        )
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(
            Timeouts.CANCEL.inWholeMilliseconds,
            request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
        )
    }

    @Test
    fun theRealCancelledProcessIsReadWithItsCancellation() = runTest {
        handler = { respond(REAL_CANCELLED_PROCESS_BODY, HttpStatusCode.OK, jsonHeaders) }

        val process = (api.cancel("50b20ddf-1eb2-4864-b20e-40a0560600d7", "Motivo ficticio") as ApiResult.Success).value

        assertEquals(ProcessStatus.CANCELLED, process.status)
        assertEquals("Motivo ficticio", process.cancellation?.reason)
        assertEquals(Instant.parse("2026-12-09T00:43:57.541234Z"), process.cancellation?.cancelledAt)
        assertEquals(Instant.parse("2026-12-08T05:26:46.912629Z"), process.confirmation?.confirmedAt)
        // El motivo tampoco va al toString del proceso (DPA-10).
        assertTrue("Motivo ficticio" !in process.toString(), process.toString())
    }

    @Test
    fun aBlankEmptyOrMissingReasonTravelsWithoutBodyNorContentType() = runTest {
        handler = { respond(REAL_PROCESS_BODY, HttpStatusCode.OK, jsonHeaders) }

        for (reason in listOf("   ", "", null)) {
            requests.clear()
            api.cancel("process-1", reason)

            val request = requests.single()
            assertIs<OutgoingContent.NoContent>(request.body, "motivo: [$reason]")
            assertNull(request.body.contentType, "motivo: [$reason]")
            assertNull(request.headers[HttpHeaders.ContentType], "motivo: [$reason]")
            assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        }
    }

    @Test
    fun theRealNotCancellableBodyKeepsItsCodeAndTheLocalStatus() = runTest {
        handler = { respond(REAL_CANCEL_NOT_CANCELLABLE_BODY, HttpStatusCode.Conflict, problemHeaders) }

        val error = assertIs<ApiError.Http>((api.cancel("process-1", null) as ApiResult.Failure).error)

        assertEquals(409, error.status)
        assertEquals("RESERVATION_NOT_CANCELLABLE", error.code)
        assertEquals("EXPIRED", error.stringProperty("processStatus"))
    }

    @Test
    fun theReasonNeverGoesToTheLogNorToToString() = runTest {
        handler = { respond("""{"status":503,"code":"CATEDRA_UNAVAILABLE"}""", HttpStatusCode.ServiceUnavailable, problemHeaders) }

        api.cancel("process-1", "motivo secreto")

        assertTrue(logs.isNotEmpty())
        assertTrue(logs.none { "secreto" in it }, "$logs")
        assertEquals("CancelReservationRequest(reason=***)", CancelReservationRequest("motivo secreto").toString())
    }

    @Test
    fun cancelWithoutAnswerIsNoResponseAndWithoutConnectionIsCouldNotConnect() = runTest {
        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8080", Timeouts.CANCEL.inWholeMilliseconds) }
        assertEquals(ApiError.NoResponse(Service.TURNOS), (api.cancel("process-1", null) as ApiResult.Failure).error)

        handler = { throw ConnectTimeoutException("connect timeout") }
        assertEquals(ApiError.CouldNotConnect(Service.TURNOS), (api.cancel("process-1", null) as ApiResult.Failure).error)
    }

    private fun weekWithStatuses(vararg statuses: String): String {
        val days = statuses.mapIndexed { index, status ->
            val slots = if (status == "AVAILABLE") """[{"startTime":"10:00:00","endTime":"10:30:00"}]""" else "[]"
            """{"date":"2026-12-${(7 + index).toString().padStart(2, '0')}","status":"$status","slots":$slots}"""
        }
        return """{"professional":{"id":202,"firstName":"Martin","lastName":"Rivas","category":{"id":101,"name":"Cardiologia","enabled":true}},""" +
            """"from":"2026-12-07","to":"2026-12-13","timeZone":"America/Argentina/Mendoza","days":[${days.joinToString(",")}]}"""
    }
}
