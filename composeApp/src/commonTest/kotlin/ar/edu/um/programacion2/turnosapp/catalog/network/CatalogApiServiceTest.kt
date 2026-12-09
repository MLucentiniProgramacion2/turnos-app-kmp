package ar.edu.um.programacion2.turnosapp.catalog.network

import ar.edu.um.programacion2.turnosapp.catalog.EMPTY_SYNC_STATUS_BODY
import ar.edu.um.programacion2.turnosapp.catalog.REAL_SYNC_STATUS_BODY
import ar.edu.um.programacion2.turnosapp.catalog.UNKNOWN_VALUES_SYNC_STATUS_BODY
import ar.edu.um.programacion2.turnosapp.catalog.UNRESOLVED_SYNC_STATUS_BODY
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Category
import ar.edu.um.programacion2.turnosapp.catalog.network.model.CategoryList
import ar.edu.um.programacion2.turnosapp.catalog.network.model.CategorySummary
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Professional
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalPage
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalQuery
import ar.edu.um.programacion2.turnosapp.catalog.network.model.RemoteVersion
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncError
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncErrorType
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncPath
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncStatus
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncSuccess
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncTrigger
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Weekday
import ar.edu.um.programacion2.turnosapp.catalog.ui.SearchFilters
import ar.edu.um.programacion2.turnosapp.catalog.ui.StatusFilter
import ar.edu.um.programacion2.turnosapp.catalog.ui.toQuery
import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.network.Timeouts
import ar.edu.um.programacion2.turnosapp.core.network.createHttpClient
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class CatalogApiServiceTest {

    private val store = SessionStore().apply { save("token-1") }
    private val logs = mutableListOf<String>()
    private val requests = mutableListOf<HttpRequestData>()
    private var handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = {
        respond(EMPTY_PAGE, HttpStatusCode.OK, jsonHeaders)
    }
    private val api = KtorCatalogApiService(
        client = createHttpClient(
            MockEngine { request ->
                requests += request
                handler(request)
            },
            tokenProvider = { store.token },
        ),
        caller = ApiCaller(logger = { logs += it }, sessionStore = store),
        baseUrl = "http://10.0.2.2:8081",
    )

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private val problemHeaders = headersOf(HttpHeaders.ContentType, "application/problem+json")

    /** Los parámetros de la query del pedido, ya decodificados. */
    private fun HttpRequestData.query(): Map<String, String> =
        url.parameters.names().associateWith { url.parameters.getAll(it)!!.single() }

    @Test
    fun eachFilterGoesWithTheNameAndFormatOfTheContractAndAbsentOnesAreNotSent() = runTest {
        val cases: List<Pair<SearchFilters, Map<String, String>>> = listOf(
            SearchFilters() to emptyMap(),
            SearchFilters(name = "   ") to emptyMap(),
            SearchFilters(status = StatusFilter.ENABLED) to emptyMap(),
            SearchFilters(status = StatusFilter.DISABLED) to mapOf("enabled" to "false"),
            SearchFilters(categoryId = 3) to mapOf("categoryId" to "3"),
            SearchFilters(name = "  Ana Pe ") to mapOf("name" to "Ana Pe"),
            SearchFilters(day = Weekday.WEDNESDAY) to mapOf("day" to "WEDNESDAY"),
            SearchFilters(day = Weekday.MONDAY, from = "08:00") to mapOf("day" to "MONDAY", "from" to "08:00"),
            SearchFilters(day = Weekday.SUNDAY, to = "12:30") to mapOf("day" to "SUNDAY", "to" to "12:30"),
            SearchFilters(7, " pérez ", StatusFilter.DISABLED, Weekday.TUESDAY, "08:00", "12:00") to mapOf(
                "categoryId" to "7", "name" to "pérez", "enabled" to "false",
                "day" to "TUESDAY", "from" to "08:00", "to" to "12:00",
            ),
        )
        for ((filters, expected) in cases) {
            requests.clear()
            api.searchProfessionals(filters.toQuery(), page = 0)

            val request = requests.single()
            assertEquals("/api/professionals", request.url.encodedPath)
            assertEquals(expected + mapOf("page" to "0", "size" to "20"), request.query(), filters.toString())
        }
    }

    @Test
    fun pageAndSizeGoInEveryRequest() = runTest {
        api.searchProfessionals(ProfessionalQuery(), page = 3)

        assertEquals(mapOf("page" to "3", "size" to "20"), requests.single().query())
    }

    @Test
    fun bothRequestsCarryTheTokenAndTheCatalogTimeout() = runTest {
        handler = { request ->
            if (request.url.encodedPath == "/api/categories") {
                respond("""{"catalogVersion":1,"categories":[]}""", HttpStatusCode.OK, jsonHeaders)
            } else {
                respond(EMPTY_PAGE, HttpStatusCode.OK, jsonHeaders)
            }
        }

        api.categories()
        api.searchProfessionals(ProfessionalQuery(), page = 0)

        assertEquals(listOf("/api/categories", "/api/professionals"), requests.map { it.url.encodedPath })
        for (request in requests) {
            assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
            assertEquals(
                Timeouts.CATALOG.inWholeMilliseconds,
                request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
            )
        }
        assertTrue(requests.first().url.parameters.isEmpty(), "categorías sin enabled: todas")
    }

    @Test
    fun categoriesAreReadIgnoringDescriptionAndUnknownKeys() = runTest {
        handler = {
            respond(
                """{"catalogVersion":12,"categories":[
                    {"id":1,"name":"Clinica medica","description":"Atencion clinica general","enabled":true},
                    {"id":2,"name":"Cardiologia","description":null,"enabled":false,"createdAt":"2026-01-01T00:00:00Z"}
                   ],"extra":"nuevo"}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        assertEquals(
            ApiResult.Success(
                CategoryList(12, listOf(Category(1, "Clinica medica", true), Category(2, "Cardiologia", false))),
            ),
            api.categories(),
        )
    }

    @Test
    fun aPageIsReadIgnoringUnknownKeys() = runTest {
        handler = {
            respond(
                """{"catalogVersion":3,"page":1,"size":20,"totalElements":24,"totalPages":2,"professionals":[
                    {"id":201,"firstName":"Ana","lastName":"Perez","enabled":false,"updatedAt":"x",
                     "category":{"id":101,"name":"Clinica medica","enabled":true,"description":"y"}}
                   ],"sortedBy":"id"}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        val expected = ProfessionalPage(
            catalogVersion = 3, page = 1, size = 20, totalElements = 24, totalPages = 2,
            professionals = listOf(Professional(201, "Ana", "Perez", false, CategorySummary(101, "Clinica medica", true))),
        )
        assertEquals(ApiResult.Success(expected), api.searchProfessionals(ProfessionalQuery(), page = 1))
    }

    @Test
    fun a503CatalogNotInitializedKeepsCodeAndRetryAfter() = runTest {
        handler = {
            respond(
                """{"type":"about:blank","title":"Service Unavailable","status":503,
                    "detail":"El catálogo todavía no tiene una versión aplicada","code":"CATALOG_NOT_INITIALIZED"}""",
                HttpStatusCode.ServiceUnavailable,
                headersOf(HttpHeaders.ContentType to listOf("application/problem+json"), HttpHeaders.RetryAfter to listOf("30")),
            )
        }

        val error = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(api.categories()).error)

        assertEquals(Service.CATALOGO, error.service)
        assertEquals(503, error.status)
        assertEquals("CATALOG_NOT_INITIALIZED", error.code)
        assertEquals(30L, error.retryAfterSeconds)
    }

    @Test
    fun a400ValidationErrorKeepsTheCode() = runTest {
        handler = {
            respond(
                """{"type":"https://www.jhipster.tech/problem/constraint-violation","title":"Method argument not valid",
                    "status":400,"detail":"Invalid request parameters","message":"error.validation",
                    "path":"/api/professionals","code":"VALIDATION_ERROR","fieldErrors":[
                    {"objectName":"professionalSearchParams","field":"timeRangeOrdered","message":"from must be before to"}]}""",
                HttpStatusCode.BadRequest,
                problemHeaders,
            )
        }

        val result = api.searchProfessionals(ProfessionalQuery(day = Weekday.MONDAY, from = "12:00", to = "08:00"), 0)
        val error = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(result).error)

        assertEquals(400, error.status)
        assertEquals("VALIDATION_ERROR", error.code)
        assertEquals(Service.CATALOGO, error.service)
    }

    @Test
    fun a401WithoutBodyExpiresTheSessionAndLogsNoToken() = runTest {
        // Como lo responde el catálogo (medido con curl): sin cuerpo, solo WWW-Authenticate.
        handler = {
            respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer error=\"invalid_token\""))
        }

        val error = assertIs<ApiError.Http>(
            assertIs<ApiResult.Failure>(api.searchProfessionals(ProfessionalQuery(), 0)).error,
        )

        assertEquals(401, error.status)
        assertNull(error.code)
        assertNull(error.body)
        assertNull(store.session.value)
        assertTrue(store.expired.value)
        assertEquals(listOf("[catálogo] HTTP 401 code=null detail=null"), logs)
    }

    @Test
    fun withoutConnectionOrWithoutAnswerEachHasItsErrorWithTheCatalogService() = runTest {
        // El plazo de conexión de Ktor es "no se pudo conectar" (el pedido no llegó). La conexión rechazada de Android
        // (java.net.ConnectException) se prueba en androidUnitTest, porque commonTest no puede usar java.net.
        handler = { throw ConnectTimeoutException("Connect timeout has expired", null) }
        assertEquals(
            ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO)),
            api.searchProfessionals(ProfessionalQuery(), 0),
        )

        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8081/api/categories", 10_000) }
        assertEquals(ApiResult.Failure(ApiError.NoResponse(Service.CATALOGO)), api.categories())

        assertEquals(
            listOf("[catálogo] CouldNotConnect: ConnectTimeoutException", "[catálogo] NoResponse: HttpRequestTimeoutException"),
            logs,
        )
    }

    @Test
    fun syncStatusGoesWithTheTokenAndTheCatalogTimeout() = runTest {
        handler = { respond(EMPTY_SYNC_STATUS_BODY, HttpStatusCode.OK, jsonHeaders) }

        api.syncStatus()

        val request = requests.single()
        assertEquals("/api/sync/status", request.url.encodedPath)
        assertTrue(request.url.parameters.isEmpty())
        assertEquals("Bearer token-1", request.headers[HttpHeaders.Authorization])
        assertEquals(
            Timeouts.CATALOG.inWholeMilliseconds,
            request.getCapabilityOrNull(HttpTimeoutCapability)?.requestTimeoutMillis,
        )
    }

    @Test
    fun theRealSyncStatusIsReadWithoutTheDescription() = runTest {
        handler = { respond(REAL_SYNC_STATUS_BODY, HttpStatusCode.OK, jsonHeaders) }

        val expected = SyncStatus(
            localVersion = 830,
            inProgress = false,
            lastSuccess = SyncSuccess(
                Instant.parse("2026-12-08T22:20:59.974222Z"),
                SyncPath.INCREMENTAL,
                SyncTrigger.KAFKA,
            ),
            remote = RemoteVersion(830, Instant.parse("2026-12-08T23:00:02.764715Z")),
            lastError = SyncError(
                Instant.parse("2026-12-08T21:06:38.272571Z"),
                SyncErrorType.REDIS_UNAVAILABLE,
                resolved = true,
            ),
        )
        assertEquals(ApiResult.Success(expected), api.syncStatus())
    }

    @Test
    fun anUnresolvedErrorAndASyncInProgressAreRead() = runTest {
        handler = { respond(UNRESOLVED_SYNC_STATUS_BODY, HttpStatusCode.OK, jsonHeaders) }

        val status = assertIs<ApiResult.Success<SyncStatus>>(api.syncStatus()).value

        assertEquals(12, status.localVersion)
        assertTrue(status.inProgress)
        assertEquals(SyncPath.SNAPSHOT, status.lastSuccess?.path)
        assertEquals(SyncTrigger.MANUAL, status.lastSuccess?.trigger)
        assertEquals(14, status.remote?.version)
        assertEquals(
            SyncError(Instant.parse("2026-11-04T13:00:00Z"), SyncErrorType.LOCK_TIMEOUT, resolved = false),
            status.lastError,
        )
    }

    @Test
    fun withoutDataEveryGroupIsNull() = runTest {
        handler = { respond(EMPTY_SYNC_STATUS_BODY, HttpStatusCode.OK, jsonHeaders) }

        assertEquals(ApiResult.Success(SyncStatus()), api.syncStatus())
    }

    @Test
    fun unknownPathTriggerAndErrorTypeFallIntoUnknown() = runTest {
        handler = { respond(UNKNOWN_VALUES_SYNC_STATUS_BODY, HttpStatusCode.OK, jsonHeaders) }

        val status = assertIs<ApiResult.Success<SyncStatus>>(api.syncStatus()).value

        assertEquals(SyncPath.UNKNOWN, status.lastSuccess?.path)
        assertEquals(SyncTrigger.UNKNOWN, status.lastSuccess?.trigger)
        assertEquals(SyncErrorType.UNKNOWN, status.lastError?.type)
        assertNull(status.remote)
    }

    @Test
    fun syncStatusWithoutConnectionOrAnswerNamesTheCatalog() = runTest {
        handler = { throw ConnectTimeoutException("Connect timeout has expired", null) }
        assertEquals(ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO)), api.syncStatus())

        handler = { throw HttpRequestTimeoutException("http://10.0.2.2:8081/api/sync/status", 10_000) }
        assertEquals(ApiResult.Failure(ApiError.NoResponse(Service.CATALOGO)), api.syncStatus())
    }

    private companion object {
        const val EMPTY_PAGE =
            """{"catalogVersion":1,"page":0,"size":20,"totalElements":0,"totalPages":0,"professionals":[]}"""
    }
}
