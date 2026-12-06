package ar.edu.um.programacion2.turnosapp.auth.network

import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.auth.network.model.LoginRequest
import ar.edu.um.programacion2.turnosapp.auth.network.model.RegisterRequest
import ar.edu.um.programacion2.turnosapp.auth.network.model.TokenResponse
import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.network.Timeouts
import ar.edu.um.programacion2.turnosapp.core.network.publicRequest
import ar.edu.um.programacion2.turnosapp.core.network.requestTimeout
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

/** Registro, login y cuenta: los endpoints de JHipster en turnos (CU-01, CU-02, CU-03). */
interface AuthApiService {
    /** `POST /api/register`, sin token. El 201 no trae nada útil para la app. */
    suspend fun register(request: RegisterRequest): ApiResult<Unit>

    /** `POST /api/authenticate`, sin token. Devuelve el JWT. */
    suspend fun authenticate(request: LoginRequest): ApiResult<String>

    /** `GET /api/account`, con token. */
    suspend fun account(): ApiResult<Account>
}

class KtorAuthApiService(
    private val client: HttpClient,
    private val caller: ApiCaller,
    private val baseUrl: String,
) : AuthApiService {

    override suspend fun register(request: RegisterRequest): ApiResult<Unit> = caller.safeCall(
        service = Service.TURNOS,
        request = {
            client.post("$baseUrl/api/register") {
                publicRequest()
                requestTimeout(Timeouts.AUTH)
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        },
        read = {},
    )

    override suspend fun authenticate(request: LoginRequest): ApiResult<String> = caller.safeCall(
        service = Service.TURNOS,
        request = {
            client.post("$baseUrl/api/authenticate") {
                publicRequest()
                requestTimeout(Timeouts.AUTH)
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        },
        read = { it.body<TokenResponse>().idToken },
    )

    override suspend fun account(): ApiResult<Account> = caller.safeCall(
        service = Service.TURNOS,
        request = {
            client.get("$baseUrl/api/account") {
                requestTimeout(Timeouts.AUTH)
            }
        },
        read = { it.body<Account>() },
    )
}
