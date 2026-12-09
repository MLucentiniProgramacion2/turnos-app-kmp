package ar.edu.um.programacion2.turnosapp.account.ui

import ar.edu.um.programacion2.turnosapp.auth.FakeAuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.catalog.FakeCatalogApiService
import ar.edu.um.programacion2.turnosapp.catalog.network.model.RemoteVersion
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncStatus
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
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class AccountViewModelTest {

    private val api = FakeAuthApiService()
    private val catalog = FakeCatalogApiService()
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
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        assertTrue(viewModel.uiState.value.isLoading)
        advanceUntilIdle()

        assertEquals(
            AccountUiState(account = Account("prueba14", "Ana", "Pérez"), catalogStatus = SyncStatus()),
            viewModel.uiState.value,
        )
        assertEquals(1, api.accountCalls)
    }

    @Test
    fun theAccountCanComeWithoutNames() = runTest {
        api.accountResult = ApiResult.Success(Account("prueba14", firstName = null, lastName = null))
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        advanceUntilIdle()

        val account = viewModel.uiState.value.account!!
        assertEquals("prueba14", account.login)
        assertNull(displayName(account))
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun eachAppearanceAsksAgainButNotWhileARequestIsInProgress() = runTest {
        val viewModel = AccountViewModel(api, catalog, store)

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
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        advanceUntilIdle()

        assertEquals("No se pudo conectar con el servicio de turnos", viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.account)

        api.accountResult = ApiResult.Success(Account("prueba14"))
        viewModel.onRetry()
        advanceUntilIdle()

        assertEquals(
            AccountUiState(account = Account("prueba14"), catalogStatus = SyncStatus()),
            viewModel.uiState.value,
        )
        assertEquals(2, api.accountCalls)
    }

    @Test
    fun a401DoesNotShowItsOwnError() = runTest {
        api.accountResult = ApiResult.Failure(ApiError.Http(Service.TURNOS, 401, body = null, retryAfterSeconds = null))
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun logoutWorksWhileTheAccountIsLoadingAndLeavesNoExpiredNotice() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.accountGate = gate
        val viewModel = AccountViewModel(api, catalog, store)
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
        val viewModel = AccountViewModel(api, catalog, store)
        viewModel.onOpened()
        advanceUntilIdle()

        viewModel.onLogout()

        assertNull(store.session.value)
        assertFalse(store.expired.value)
    }

    @Test
    fun whenOpenedItAlsoLoadsTheCatalogStatus() = runTest {
        val status = SyncStatus(localVersion = 830, remote = RemoteVersion(830, Instant.parse("2026-12-08T23:00:02Z")))
        catalog.syncStatusResult = ApiResult.Success(status)
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        assertTrue(viewModel.uiState.value.isCatalogStatusLoading)
        advanceUntilIdle()

        assertEquals(status, viewModel.uiState.value.catalogStatus)
        assertFalse(viewModel.uiState.value.isCatalogStatusLoading)
        assertNull(viewModel.uiState.value.catalogStatusError)
        assertEquals(1, catalog.syncStatusCalls)
    }

    @Test
    fun aCatalogErrorDoesNotTouchTheAccountNorTheLogout() = runTest {
        api.accountResult = ApiResult.Success(Account("prueba14", "Ana", "Pérez"))
        catalog.syncStatusResult = ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO))
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("No se pudo conectar con el servicio de catálogo", state.catalogStatusError)
        assertNull(state.catalogStatus)
        assertEquals(Account("prueba14", "Ana", "Pérez"), state.account)
        assertNull(state.errorMessage)

        viewModel.onLogout()
        assertNull(store.session.value)
    }

    @Test
    fun anAccountErrorDoesNotTouchTheCatalogStatus() = runTest {
        api.accountResult = ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        advanceUntilIdle()

        assertEquals("El servicio de turnos no respondió", viewModel.uiState.value.errorMessage)
        assertEquals(SyncStatus(), viewModel.uiState.value.catalogStatus)
        assertNull(viewModel.uiState.value.catalogStatusError)
    }

    @Test
    fun refreshAsksOnlyForTheCatalogStatusAndRetryOnlyForTheAccount() = runTest {
        val viewModel = AccountViewModel(api, catalog, store)
        viewModel.onOpened()
        advanceUntilIdle()
        assertEquals(1, api.accountCalls)
        assertEquals(1, catalog.syncStatusCalls)

        viewModel.onRefreshCatalogStatus()
        advanceUntilIdle()
        assertEquals(1, api.accountCalls)
        assertEquals(2, catalog.syncStatusCalls)

        viewModel.onRetry()
        advanceUntilIdle()
        assertEquals(2, api.accountCalls)
        assertEquals(2, catalog.syncStatusCalls)
    }

    @Test
    fun refreshAfterAnErrorClearsItAndLoadsAgain() = runTest {
        catalog.syncStatusResult = ApiResult.Failure(ApiError.NoResponse(Service.CATALOGO))
        val viewModel = AccountViewModel(api, catalog, store)
        viewModel.onOpened()
        advanceUntilIdle()
        assertEquals("El servicio de catálogo no respondió", viewModel.uiState.value.catalogStatusError)

        catalog.syncStatusResult = ApiResult.Success(SyncStatus(localVersion = 830))
        val gate = CompletableDeferred<Unit>()
        catalog.syncStatusGate = gate
        viewModel.onRefreshCatalogStatus()
        runCurrent()
        assertNull(viewModel.uiState.value.catalogStatusError, "el error se va al reintentar")
        assertTrue(viewModel.uiState.value.isCatalogStatusLoading)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(SyncStatus(localVersion = 830), viewModel.uiState.value.catalogStatus)
    }

    @Test
    fun thePreviousStatusStaysVisibleWhileRefreshingAndNoSecondRequestIsSent() = runTest {
        catalog.syncStatusResult = ApiResult.Success(SyncStatus(localVersion = 830))
        val viewModel = AccountViewModel(api, catalog, store)
        viewModel.onOpened()
        advanceUntilIdle()

        catalog.syncStatusResult = ApiResult.Success(SyncStatus(localVersion = 831))
        val gate = CompletableDeferred<Unit>()
        catalog.syncStatusGate = gate
        viewModel.onRefreshCatalogStatus()
        viewModel.onRefreshCatalogStatus() // un segundo toque con el pedido en curso
        viewModel.onOpened() // o la pestaña que vuelve a aparecer
        runCurrent()
        assertEquals(SyncStatus(localVersion = 830), viewModel.uiState.value.catalogStatus)
        assertEquals(2, catalog.syncStatusCalls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(SyncStatus(localVersion = 831), viewModel.uiState.value.catalogStatus)
        assertEquals(2, catalog.syncStatusCalls)
    }

    @Test
    fun aCatalog401DoesNotShowItsOwnError() = runTest {
        catalog.syncStatusResult =
            ApiResult.Failure(ApiError.Http(Service.CATALOGO, 401, body = null, retryAfterSeconds = null))
        val viewModel = AccountViewModel(api, catalog, store)

        viewModel.onOpened()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.catalogStatusError)
        assertFalse(viewModel.uiState.value.isCatalogStatusLoading)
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
