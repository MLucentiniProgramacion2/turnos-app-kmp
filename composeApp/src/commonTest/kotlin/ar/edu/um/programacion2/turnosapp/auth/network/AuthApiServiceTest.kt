package ar.edu.um.programacion2.turnosapp.auth.network

import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.auth.network.model.LoginRequest
import ar.edu.um.programacion2.turnosapp.auth.network.model.RegisterRequest
import ar.edu.um.programacion2.turnosapp.auth.network.model.TokenResponse
import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.createHttpClient
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthApiServiceTest {

    private val store = SessionStore()
    private val logs = mutableListOf<String>()
    private val requests = mutableListOf<HttpRequestData>()
    private var handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = {
        respond("", HttpStatusCode.OK)
    }
    private val api = KtorAuthApiService(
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

    private fun bodyOf(request: HttpRequestData): JsonObject =
        Json.parseToJsonElement((request.body as TextContent).text).jsonObject

    private val registerRequest = RegisterRequest.of(
        login = "ana_p",
        password = "clave-de-prueba",
        firstName = "Ana",
        lastName = "Pérez",
        email = "ana@example.com",
        imageUrl = "",
    )

    @Test
    fun theTokenGoesInAccountButNotInRegisterNorAuthenticate() = runTest {
        store.save("token-1")
        handler = { request ->
            when (request.url.encodedPath) {
                "/api/authenticate" -> respond("""{"id_token":"token-2"}""", HttpStatusCode.OK, jsonHeaders)
                "/api/account" -> respond("""{"login":"ana_p"}""", HttpStatusCode.OK, jsonHeaders)
                else -> respond("", HttpStatusCode.Created)
            }
        }

        api.register(registerRequest)
        api.authenticate(LoginRequest.of("ana_p", "clave-de-prueba"))
        api.account()

        assertEquals(
            listOf(
                Triple(HttpMethod.Post, "/api/register", null),
                Triple(HttpMethod.Post, "/api/authenticate", null),
                Triple(HttpMethod.Get, "/api/account", "Bearer token-1"),
            ),
            requests.map { Triple(it.method, it.url.encodedPath, it.headers[HttpHeaders.Authorization]) },
        )
    }

    @Test
    fun authenticateSendsJsonWithRememberMeFalseAndReturnsTheToken() = runTest {
        handler = { respond("""{"id_token":"eyJ.token"}""", HttpStatusCode.OK, jsonHeaders) }

        val result = api.authenticate(LoginRequest.of("ana_p", "clave-de-prueba"))

        assertEquals(ApiResult.Success("eyJ.token"), result)
        val request = requests.single()
        assertEquals("http://10.0.2.2:8080/api/authenticate", request.url.toString())
        assertEquals(ContentType.Application.Json, request.body.contentType?.withoutParameters())
        assertEquals(
            Json.parseToJsonElement("""{"username":"ana_p","password":"clave-de-prueba","rememberMe":false}"""),
            bodyOf(request),
        )
    }

    @Test
    fun register201WithEmptyBodyIsSuccess() = runTest {
        handler = { respond("", HttpStatusCode.Created) }

        val result = api.register(registerRequest)

        assertEquals(ApiResult.Success(Unit), result)
        val request = requests.single()
        assertEquals(ContentType.Application.Json, request.body.contentType?.withoutParameters())
        assertEquals(
            Json.parseToJsonElement(
                """{"login":"ana_p","password":"clave-de-prueba","firstName":"Ana","lastName":"Pérez",
                   "email":"ana@example.com","langKey":"es"}""",
            ),
            bodyOf(request),
            "sin imageUrl si quedó vacía, y con langKey es",
        )
    }

    @Test
    fun registerSendsTheImageUrlWhenItWasFilledIn() = runTest {
        handler = { respond("", HttpStatusCode.Created) }

        api.register(registerRequest.copy(imageUrl = "https://example.com/ana.png"))

        assertEquals("\"https://example.com/ana.png\"", bodyOf(requests.single())["imageUrl"].toString())
    }

    @Test
    fun aRegister400KeepsTypeAndFieldErrorsInTheBody() = runTest {
        handler = {
            respond(
                """{"type":"https://www.jhipster.tech/problem/login-already-used","title":"Login name already used!",
                    "status":400,"message":"error.userexists","path":"/api/register"}""",
                HttpStatusCode.BadRequest,
                problemHeaders,
            )
        }
        val alreadyUsed = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(api.register(registerRequest)).error)

        assertEquals(400, alreadyUsed.status)
        assertNull(alreadyUsed.code, "los tres errores de type del registro no traen code")
        assertEquals("https://www.jhipster.tech/problem/login-already-used", alreadyUsed.stringProperty("type"))

        handler = {
            respond(
                """{"type":"https://www.jhipster.tech/problem/constraint-violation","status":400,
                    "code":"VALIDATION_ERROR","fieldErrors":[
                    {"objectName":"managedUserVM","field":"email","message":"must be a well-formed email address"}]}""",
                HttpStatusCode.BadRequest,
                problemHeaders,
            )
        }
        val validation = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(api.register(registerRequest)).error)

        assertEquals("VALIDATION_ERROR", validation.code)
        assertTrue(validation.body?.containsKey("fieldErrors") == true)
    }

    @Test
    fun accountReadsLoginFirstNameAndLastNameAndIgnoresTheRest() = runTest {
        store.save("token-1")
        handler = {
            respond(
                """{"id":3,"login":"ana_p","firstName":"Ana","lastName":"Pérez","email":"ana@example.com",
                    "activated":true,"langKey":"es","authorities":["ROLE_USER"],"createdBy":"anonymousUser"}""",
                HttpStatusCode.OK,
                jsonHeaders,
            )
        }

        assertEquals(ApiResult.Success(Account("ana_p", "Ana", "Pérez")), api.account())
    }

    @Test
    fun a401InAccountExpiresTheSession() = runTest {
        store.save("token-1")
        handler = {
            respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer error=\"invalid_token\""))
        }

        val error = assertIs<ApiError.Http>(assertIs<ApiResult.Failure>(api.account()).error)

        assertEquals(401, error.status)
        assertNull(store.session.value)
        assertTrue(store.expired.value)
    }

    @Test
    fun theTokenOfARejectedRequestDoesNotAppearInTheLogNorInTheErrorNorInAnyMessage() = runTest {
        val token = "eyJhbGciOiJIUzUxMiJ9.token-que-no-tiene-que-aparecer"
        store.save(token)
        handler = {
            respond("", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.WWWAuthenticate, "Bearer error=\"invalid_token\""))
        }

        val error = assertIs<ApiResult.Failure>(api.account()).error

        assertNull(store.session.value, "el 401 sí cerró la sesión con ese token")
        assertEquals(listOf("[turnos] HTTP 401 code=null detail=null"), logs)
        val texts = logs + error.toString() + commonErrorMessage(error) + store.session.value.toString()
        assertTrue(texts.none { "token-que-no-tiene-que-aparecer" in it || "eyJ" in it }, texts.toString())
    }

    @Test
    fun a401InAuthenticateIsWrongCredentialsAndDoesNotTouchTheSession() = runTest {
        // Un estado raro (no debería haber sesión en el login), justamente para ver que el 401 público no la cierra.
        store.save("token-1")
        handler = {
            respond(
                """{"type":"https://www.jhipster.tech/problem/problem-with-message","title":"Unauthorized",
                    "status":401,"detail":"Bad credentials","path":"/api/authenticate","message":"error.http.401"}""",
                HttpStatusCode.Unauthorized,
                problemHeaders,
            )
        }

        val error = assertIs<ApiError.Http>(
            assertIs<ApiResult.Failure>(api.authenticate(LoginRequest.of("ana_p", "mala"))).error,
        )

        assertEquals(401, error.status)
        assertNull(error.code)
        assertEquals("token-1", store.token)
        assertFalse(store.expired.value)
    }

    @Test
    fun theDtosDoNotShowThePasswordNorTheToken() {
        val texts = listOf(
            LoginRequest.of("ana_p", "clave-de-prueba").toString(),
            registerRequest.toString(),
            TokenResponse("eyJ.secreto").toString(),
        )
        assertTrue(texts.none { "clave-de-prueba" in it || "eyJ.secreto" in it }, texts.toString())
    }
}
