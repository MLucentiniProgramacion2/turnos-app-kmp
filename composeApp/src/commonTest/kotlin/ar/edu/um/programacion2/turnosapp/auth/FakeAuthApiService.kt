package ar.edu.um.programacion2.turnosapp.auth

import ar.edu.um.programacion2.turnosapp.auth.network.AuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.auth.network.model.LoginRequest
import ar.edu.um.programacion2.turnosapp.auth.network.model.RegisterRequest
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import kotlinx.coroutines.CompletableDeferred

/** Un [AuthApiService] falso para probar los ViewModels: devuelve lo que se le indica y anota lo que recibió. */
class FakeAuthApiService : AuthApiService {
    var registerResult: ApiResult<Unit> = ApiResult.Success(Unit)
    var authenticateResult: ApiResult<String> = ApiResult.Success("token-de-prueba")
    var accountResult: ApiResult<Account> = ApiResult.Success(Account("ana_p", "Ana", "Pérez"))

    val registerRequests = mutableListOf<RegisterRequest>()
    val authenticateRequests = mutableListOf<LoginRequest>()
    var accountCalls = 0

    /** Si no es `null`, `account()` espera a que el test la complete: el pedido queda en curso. */
    var accountGate: CompletableDeferred<Unit>? = null

    override suspend fun register(request: RegisterRequest): ApiResult<Unit> {
        registerRequests += request
        return registerResult
    }

    override suspend fun authenticate(request: LoginRequest): ApiResult<String> {
        authenticateRequests += request
        return authenticateResult
    }

    override suspend fun account(): ApiResult<Account> {
        accountCalls++
        accountGate?.await()
        return accountResult
    }
}
