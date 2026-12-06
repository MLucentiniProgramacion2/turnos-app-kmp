package ar.edu.um.programacion2.turnosapp.account.ui

import ar.edu.um.programacion2.turnosapp.auth.FakeAuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {

    private val api = FakeAuthApiService()
    private val store = SessionStore().apply { save("token-de-prueba") }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun whenOpenedItLoadsTheAccount() = runTest {
        api.accountResult = ApiResult.Success(Account("prueba14", "Ana", "Pérez"))
        val viewModel = AccountViewModel(api, store)

        viewModel.onOpened()
        assertTrue(viewModel.uiState.value.isLoading)
        advanceUntilIdle()

        assertEquals(AccountUiState(account = Account("prueba14", "Ana", "Pérez")), viewModel.uiState.value)
        assertEquals(1, api.accountCalls)
    }

    @Test
    fun theAccountCanComeWithoutNames() = runTest {
        api.accountResult = ApiResult.Success(Account("prueba14", firstName = null, lastName = null))
        val viewModel = AccountViewModel(api, store)

        viewModel.onOpened()
        advanceUntilIdle()

        val account = viewModel.uiState.value.account!!
        assertEquals("prueba14", account.login)
        assertNull(displayName(account))
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun eachAppearanceAsksAgainButNotWhileARequestIsInProgress() = runTest {
        val viewModel = AccountViewModel(api, store)

        viewModel.onOpened()
        viewModel.onOpened() // por ejemplo, al rotar con el pedido en curso
        advanceUntilIdle()
        assertEquals(1, api.accountCalls)

        viewModel.onOpened() // vuelve a la pestaña
        advanceUntilIdle()
        assertEquals(2, api.accountCalls)
    }

    @Test
    fun anErrorShowsTheCommonMessageAndRetryLoadsAgain() = runTest {
        api.accountResult = ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
        val viewModel = AccountViewModel(api, store)

        viewModel.onOpened()
        advanceUntilIdle()

        assertEquals("No se pudo conectar con el servicio de turnos", viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.account)

        api.accountResult = ApiResult.Success(Account("prueba14"))
        viewModel.onRetry()
        advanceUntilIdle()

        assertEquals(AccountUiState(account = Account("prueba14")), viewModel.uiState.value)
        assertEquals(2, api.accountCalls)
    }

    @Test
    fun a401DoesNotShowItsOwnError() = runTest {
        api.accountResult = ApiResult.Failure(ApiError.Http(Service.TURNOS, 401, body = null, retryAfterSeconds = null))
        val viewModel = AccountViewModel(api, store)

        viewModel.onOpened()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun logoutWorksWhileTheAccountIsLoadingAndLeavesNoExpiredNotice() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.accountGate = gate
        val viewModel = AccountViewModel(api, store)
        viewModel.onOpened()
        runCurrent()
        assertEquals(1, api.accountCalls, "el pedido está en curso")

        viewModel.onLogout()

        assertNull(store.session.value)
        assertFalse(store.expired.value, "cerrar sesión no es una sesión vencida")

        gate.complete(Unit) // la respuesta llega después y no reabre nada
        advanceUntilIdle()
        assertNull(store.session.value)
    }

    @Test
    fun logoutWorksAfterAnError() = runTest {
        api.accountResult = ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        val viewModel = AccountViewModel(api, store)
        viewModel.onOpened()
        advanceUntilIdle()

        viewModel.onLogout()

        assertNull(store.session.value)
        assertFalse(store.expired.value)
    }

    @Test
    fun theErrorMessageAndTheNameArePureFunctions() {
        val errors: List<Pair<ApiError, String?>> = listOf(
            ApiError.Http(Service.TURNOS, 401, null, null) to null,
            ApiError.Http(Service.TURNOS, 400, null, null) to "No se pudo completar la operación en el servicio de turnos",
            ApiError.Http(Service.TURNOS, 503, null, null) to "El servicio de turnos tuvo un error. Probá de nuevo",
            ApiError.NoResponse(Service.TURNOS) to "El servicio de turnos no respondió",
        )
        for ((error, expected) in errors) assertEquals(expected, accountErrorMessage(error), error.toString())

        val names: List<Pair<Account, String?>> = listOf(
            Account("a", "Ana", "Pérez") to "Ana Pérez",
            Account("a", "Ana", null) to "Ana",
            Account("a", null, "Pérez") to "Pérez",
            Account("a", " ", "") to null,
            Account("a", null, null) to null,
        )
        for ((account, expected) in names) assertEquals(expected, displayName(account), account.toString())
    }
}
