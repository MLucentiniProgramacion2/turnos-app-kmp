package ar.edu.um.programacion2.turnosapp.auth.ui

import ar.edu.um.programacion2.turnosapp.auth.FakeAuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.LoginRequest
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val api = FakeAuthApiService()
    private val store = SessionStore()

    // viewModelScope corre en Dispatchers.Main, que en un test de la JVM no existe: se reemplaza por un dispatcher de
    // test. Con StandardTestDispatcher, lo que lanza el ViewModel queda en cola hasta advanceUntilIdle().
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModelWithCredentials(username: String = "ana_p", password: String = "clave-de-prueba") =
        LoginViewModel(api, store).apply {
            onUsernameChanged(username)
            onPasswordChanged(password)
        }

    @Test
    fun aSuccessfulLoginSavesTheSessionAndLeavesThePasswordEmpty() = runTest {
        val viewModel = viewModelWithCredentials(username = " ana_p ")

        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals("token-de-prueba", store.token)
        assertEquals(listOf(LoginRequest("ana_p", "clave-de-prueba", rememberMe = false)), api.authenticateRequests)
        val state = viewModel.uiState.value
        assertEquals("", state.password)
        assertFalse(state.isSubmitting)
        assertNull(state.errorMessage)
    }

    @Test
    fun thePasswordLeavesTheStateAsSoonAsTheRequestIsSent() = runTest {
        val viewModel = viewModelWithCredentials()

        viewModel.onSubmit()

        assertEquals("", viewModel.uiState.value.password)
        assertTrue(viewModel.uiState.value.isSubmitting)
    }

    @Test
    fun aSecondSubmitWhileSubmittingDoesNotSendAnotherRequest() = runTest {
        val viewModel = viewModelWithCredentials()

        viewModel.onSubmit()
        viewModel.onPasswordChanged("clave-de-prueba") // aunque vuelva a escribir la contraseña
        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals(1, api.authenticateRequests.size)
    }

    @Test
    fun withoutUsernameOrPasswordNothingIsSent() = runTest {
        listOf("" to "clave", "   " to "clave", "ana_p" to "").forEach { (username, password) ->
            viewModelWithCredentials(username, password).onSubmit()
        }
        advanceUntilIdle()

        assertTrue(api.authenticateRequests.isEmpty())
    }

    @Test
    fun a401IsWrongCredentialsWithoutTheRetryHintAndWithoutPassword() = runTest {
        api.authenticateResult = ApiResult.Failure(ApiError.Http(Service.TURNOS, 401, body = null, retryAfterSeconds = null))
        val viewModel = viewModelWithCredentials()

        viewModel.onSubmit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("Usuario o contraseña incorrectos", state.errorMessage)
        assertFalse(state.showRetryHint)
        assertEquals("", state.password)
        assertNull(store.session.value)
        assertFalse(state.sessionExpired, "el 401 del login no es una sesión vencida")
    }

    @Test
    fun a400ValidationErrorIsAlsoWrongCredentials() = runTest {
        api.authenticateResult = ApiResult.Failure(
            ApiError.Http(Service.TURNOS, 400, JsonObject(mapOf("code" to JsonPrimitive("VALIDATION_ERROR"))), null),
        )
        val viewModel = viewModelWithCredentials(password = "abc")

        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals("Usuario o contraseña incorrectos", viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.showRetryHint)
        assertEquals("", viewModel.uiState.value.password)
    }

    @Test
    fun withoutConnectionItShowsTheCommonMessageAndTheHintAndRetryingIsLoggingInAgain() = runTest {
        api.authenticateResult = ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
        val viewModel = viewModelWithCredentials()

        viewModel.onSubmit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("No se pudo conectar con el servicio de turnos", state.errorMessage)
        assertTrue(state.showRetryHint)
        assertEquals("", state.password)
        assertFalse(state.canSubmit, "para reintentar hay que escribir la contraseña de nuevo")

        viewModel.onPasswordChanged("clave-de-prueba")
        api.authenticateResult = ApiResult.Success("token-de-prueba")
        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals("token-de-prueba", store.token)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun theExpiredNoticeShowsWhenTheSessionExpiredAndGoesAwayAfterLoggingIn() = runTest {
        store.save("token-viejo")
        store.expire("token-viejo")
        val viewModel = viewModelWithCredentials()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.sessionExpired)

        viewModel.onSubmit()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.sessionExpired)
    }

    @Test
    fun withoutAnExpiredSessionThereIsNoNotice() = runTest {
        val viewModel = LoginViewModel(api, store)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.sessionExpired)
    }

    @Test
    fun afterRegisteringItStartsWithTheUsernameAndTheNoticeUntilItSubmits() = runTest {
        val viewModel = LoginViewModel(api, store, initialUsername = "ana_p", accountCreated = true)

        assertEquals("ana_p", viewModel.uiState.value.username)
        assertEquals("Cuenta creada. Ya podés iniciar sesión", viewModel.uiState.value.infoMessage)

        viewModel.onPasswordChanged("clave-de-prueba")
        viewModel.onSubmit()

        assertNull(viewModel.uiState.value.infoMessage)
    }

    @Test
    fun afterAnExpiredSessionAndARegistrationOnlyTheAccountCreatedNoticeShows() = runTest {
        // sesión vencida -> "Crear cuenta" -> registro correcto -> vuelta al login
        store.save("token-viejo")
        store.expire("token-viejo")
        api.authenticateResult = ApiResult.Failure(ApiError.Http(Service.TURNOS, 401, body = null, retryAfterSeconds = null))
        val viewModel = LoginViewModel(api, store, initialUsername = "ana_p", accountCreated = true)
        advanceUntilIdle()

        assertEquals("Cuenta creada. Ya podés iniciar sesión", viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.sessionExpired, "un solo aviso: el de la cuenta creada")

        viewModel.onPasswordChanged("clave-mal")
        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals("Usuario o contraseña incorrectos", viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.infoMessage)
        assertFalse(viewModel.uiState.value.sessionExpired, "no reaparece después de un login fallido")
        assertTrue(store.expired.value, "SessionStore no se toca: sigue siendo la única fuente del vencimiento")
    }

    @Test
    fun withoutRegisteringThereIsNoNoticeNorUsername() {
        val state = LoginViewModel(api, store).uiState.value

        assertEquals("", state.username)
        assertNull(state.infoMessage)
    }

    @Test
    fun thePasswordIsNotInToString() {
        val text = LoginUiState(username = "ana_p", password = "clave-de-prueba").toString()

        assertFalse("clave-de-prueba" in text, text)
    }
}
