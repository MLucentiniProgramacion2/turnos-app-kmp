package ar.edu.um.programacion2.turnosapp.core.network

import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class ApiCallerTest {

    @Serializable
    private data class Dto(val id: Long, val name: String)

    private val logs = mutableListOf<String>()
    private val caller = ApiCaller(logger = { logs += it }, sessionStore = SessionStore())

    /** Un pedido GET contra un servidor falso que responde con [handler]. */
    private suspend fun call(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): ApiResult<Dto> {
        val client = createHttpClient(MockEngine(handler))
        return caller.safeCall(
            service = Service.TURNOS,
            request = { client.get("http://10.0.2.2:8080/api/x") },
            read = { it.body<Dto>() },
        )
    }

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private val problemHeaders = headersOf(HttpHeaders.ContentType, "application/problem+json")

    @Test
    fun aSuccessfulResponseIsReadIntoTheDto() = runTest {
        val result = call { respond("""{"id":7,"name":"Ana","extra":true}""", HttpStatusCode.OK, jsonHeaders) }

        assertEquals(ApiResult.Success(Dto(7, "Ana")), result)
    }

    @Test
    fun aProblemJsonWithCodeKeepsStatusCodeAndBody() = runTest {
        val body = """
            {"type":"https://www.jhipster.tech/problem/problem-with-message","title":"Conflict","status":409,
             "detail":"Reservation already in progress","path":"/api/reservation-processes",
             "code":"RESERVATION_IN_PROGRESS","processId":"abc"}
        """.trimIndent()

        val error = assertIs<ApiResult.Failure>(call { respond(body, HttpStatusCode.Conflict, problemHeaders) }).error

        val http = assertIs<ApiError.Http>(error)
        assertEquals(Service.TURNOS, http.service)
        assertEquals(409, http.status)
        assertEquals("RESERVATION_IN_PROGRESS", http.code)
        assertEquals("abc", http.stringProperty("processId"))
        // Al log van el status, el code y el detail, pero nunca el resto del cuerpo.
        assertEquals(listOf("[turnos] HTTP 409 code=RESERVATION_IN_PROGRESS detail=Reservation already in progress"), logs)
        assertTrue(logs.none { "/api/reservation-processes" in it || "abc" in it })
    }

    @Test
    fun a401WithoutBodyHasNoCodeAndNoBody() = runTest {
        val result = call {
            respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer error=\"invalid_token\""))
        }

        val http = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(result).error)
        assertEquals(401, http.status)
        assertNull(http.code)
        assertNull(http.body)
        assertTrue(logs.none { "invalid_token" in it }, "los headers no van al log")
    }

    @Test
    fun a503KeepsRetryAfterInSeconds() = runTest {
        val result = call {
            respond(
                """{"status":503,"code":"CATALOG_NOT_INITIALIZED"}""",
                HttpStatusCode.ServiceUnavailable,
                headersOf(HttpHeaders.ContentType to listOf("application/problem+json"), HttpHeaders.RetryAfter to listOf("30")),
            )
        }

        val http = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(result).error)
        assertEquals("CATALOG_NOT_INITIALIZED", http.code)
        assertEquals(30L, http.retryAfterSeconds)
    }

    @Test
    fun anErrorBodyThatIsNotAJsonObjectIsToleratedAsNoBody() = runTest {
        val cases = listOf(
            "<html>Bad gateway</html>" to "text/html",
            "[1,2]" to "application/json",
            """{"code": """ to "application/problem+json",
        )
        for ((content, type) in cases) {
            val result = call { respond(content, HttpStatusCode.BadGateway, headersOf(HttpHeaders.ContentType, type)) }

            val http = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(result).error, content)
            assertEquals(502, http.status, content)
            assertNull(http.body, content)
            assertNull(http.code, content)
        }
    }

    @Test
    fun anUnreadable2xxIsUnreadable() = runTest {
        val cases = listOf(
            "{roto" to "application/json",
            """{"id":"no es un número","name":"Ana"}""" to "application/json",
            """{"id":7}""" to "application/json",
            "hola" to "text/plain",
        )
        for ((content, type) in cases) {
            val result = call { respond(content, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, type)) }

            assertEquals(ApiResult.Failure(ApiError.Unreadable(Service.TURNOS)), result, content)
        }
    }

    // Las excepciones son las que llegan con CIO en Android (medición 5 del issue #5). La conexión rechazada
    // (java.net.ConnectException) está en androidUnitTest, porque commonTest no puede usar java.net.

    @Test
    fun aConnectTimeoutIsCouldNotConnect() = runTest {
        val result = call { throw ConnectTimeoutException("Connect timeout has expired", null) }

        assertEquals(ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS)), result)
        assertEquals(listOf("[turnos] CouldNotConnect: ConnectTimeoutException"), logs)
    }

    @Test
    fun aRequestTimeoutIsNoResponse() = runTest {
        val result = call { throw HttpRequestTimeoutException("http://10.0.2.2:8080/api/x", 10_000) }

        assertEquals(ApiResult.Failure(ApiError.NoResponse(Service.TURNOS)), result)
    }

    @Test
    fun anotherIoErrorMayHaveArrivedSoItIsNoResponse() = runTest {
        val result = call { throw IOException("Connection reset") }

        assertEquals(ApiResult.Failure(ApiError.NoResponse(Service.TURNOS)), result)
    }

    @Test
    fun anUnexpectedExceptionIsNoResponseButTheLogSaysItMayBeABug() = runTest {
        val result = call { throw IllegalStateException("Serializer for class 'LoginRequest' is not found: maxi") }

        assertEquals(ApiResult.Failure(ApiError.NoResponse(Service.TURNOS)), result)
        assertEquals(
            listOf("[turnos] NoResponse por un error inesperado (posible bug): java.lang.IllegalStateException"),
            logs,
        )
        assertTrue(logs.none { "maxi" in it }, "el mensaje de la excepción no va al log")
    }

    @Test
    fun cancellationIsRethrown() = runTest {
        assertFailsWith<CancellationException> {
            call { throw CancellationException("la pantalla se cerró") }
        }
    }

    @Test
    fun theDefaultTimeoutsApplyAndAnOperationOverridesTheRequestTimeout() = runTest {
        val seen = mutableListOf<Pair<Long?, Long?>>()
        val client = createHttpClient(MockEngine { request ->
            val timeouts = request.getCapabilityOrNull(HttpTimeoutCapability)
            seen += timeouts?.connectTimeoutMillis to timeouts?.requestTimeoutMillis
            respond("""{"id":1,"name":"x"}""", HttpStatusCode.OK, jsonHeaders)
        })

        client.get("http://10.0.2.2:8080/a")
        client.get("http://10.0.2.2:8080/b") { requestTimeout(20.seconds) }

        assertEquals(listOf<Pair<Long?, Long?>>(5_000L to 10_000L, 5_000L to 20_000L), seen)
    }
}
