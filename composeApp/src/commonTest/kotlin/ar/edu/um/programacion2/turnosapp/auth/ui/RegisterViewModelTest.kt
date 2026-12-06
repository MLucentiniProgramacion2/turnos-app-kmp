package ar.edu.um.programacion2.turnosapp.auth.ui

import ar.edu.um.programacion2.turnosapp.auth.FakeAuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.RegisterRequest
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterMessages as M
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.AppJson
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterViewModelTest {

    private val api = FakeAuthApiService()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun filledViewModel(imageUrl: String = "") = RegisterViewModel(api).apply {
        onLoginChanged(" ana_p ")
        onPasswordChanged("clave-de-prueba")
        onPasswordConfirmationChanged("clave-de-prueba")
        onFirstNameChanged("Ana")
        onLastNameChanged("Pérez")
        onEmailChanged("ana@example.com")
        onImageUrlChanged(imageUrl)
    }

    @Test
    fun aSuccessfulRegisterSendsTheRequestClearsThePasswordsAndReturnsToTheLogin() = runTest {
        val viewModel = filledViewModel()

        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals(
            listOf(RegisterRequest("ana_p", "clave-de-prueba", "Ana", "Pérez", "ana@example.com", "es", imageUrl = null)),
            api.registerRequests,
        )
        val state = viewModel.uiState.value
        assertEquals("", state.form.password)
        assertEquals("", state.form.passwordConfirmation)
        assertFalse(state.isSubmitting)
        assertEquals("ana_p", state.registeredLogin)

        viewModel.onRegisteredHandled()

        assertNull(viewModel.uiState.value.registeredLogin)
    }

    @Test
    fun theImageUrlIsSentOnlyIfItWasFilled() = runTest {
        filledViewModel(imageUrl = "https://example.com/ana.png").onSubmit()
        advanceUntilIdle()

        assertEquals("https://example.com/ana.png", api.registerRequests.single().imageUrl)
    }

    @Test
    fun thePasswordsLeaveTheStateAsSoonAsTheRequestIsSent() = runTest {
        val viewModel = filledViewModel()

        viewModel.onSubmit()

        assertTrue(viewModel.uiState.value.isSubmitting)
        assertEquals("", viewModel.uiState.value.form.password)
        assertEquals("", viewModel.uiState.value.form.passwordConfirmation)
    }

    @Test
    fun anInvalidFormSendsNothingAndKeepsThePasswords() = runTest {
        val viewModel = filledViewModel().apply { onPasswordConfirmationChanged("otra-clave") }

        viewModel.onSubmit()
        advanceUntilIdle()

        assertTrue(api.registerRequests.isEmpty())
        val state = viewModel.uiState.value
        assertEquals(mapOf(RegisterField.PASSWORD_CONFIRMATION to M.CONFIRMATION_MISMATCH), state.fieldErrors)
        assertEquals("clave-de-prueba", state.form.password, "no hubo pedido: la contraseña queda")
    }

    @Test
    fun editingAFieldRemovesOnlyItsError() = runTest {
        val viewModel = RegisterViewModel(api)
        viewModel.onSubmit()
        assertEquals(RegisterField.entries.toSet() - RegisterField.IMAGE_URL, viewModel.uiState.value.fieldErrors.keys)

        viewModel.onEmailChanged("ana@example.com")

        assertFalse(RegisterField.EMAIL in viewModel.uiState.value.fieldErrors)
        assertTrue(RegisterField.LOGIN in viewModel.uiState.value.fieldErrors)
    }

    @Test
    fun aTakenLoginMarksTheFieldKeepsTheOtherDataAndClearsThePasswords() = runTest {
        api.registerResult = ApiResult.Failure(
            ApiError.Http(
                Service.TURNOS,
                400,
                AppJson.parseToJsonElement("""{"type":"https://www.jhipster.tech/problem/login-already-used"}""").jsonObject,
                retryAfterSeconds = null,
            ),
        )
        val viewModel = filledViewModel()

        viewModel.onSubmit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(mapOf(RegisterField.LOGIN to M.LOGIN_TAKEN), state.fieldErrors)
        assertNull(state.errorMessage)
        assertEquals(" ana_p ", state.form.login)
        assertEquals("ana@example.com", state.form.email)
        assertEquals("", state.form.password)
        assertEquals("", state.form.passwordConfirmation)
        assertNull(state.registeredLogin)
    }

    @Test
    fun withoutConnectionItShowsTheCommonMessageAndTheHintAndClearsThePasswords() = runTest {
        api.registerResult = ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
        val viewModel = filledViewModel()

        viewModel.onSubmit()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("No se pudo conectar con el servicio de turnos", state.errorMessage)
        assertTrue(state.showRetryHint)
        assertEquals("", state.form.password)
        assertEquals("", state.form.passwordConfirmation)

        // Reintentar es escribir las contraseñas de nuevo y volver a tocar "Registrarme".
        viewModel.onSubmit()
        assertEquals(1, api.registerRequests.size, "sin las contraseñas no se manda nada")
        viewModel.onPasswordChanged("clave-de-prueba")
        viewModel.onPasswordConfirmationChanged("clave-de-prueba")
        api.registerResult = ApiResult.Success(Unit)
        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals(2, api.registerRequests.size)
        assertNull(viewModel.uiState.value.errorMessage)
        assertEquals("ana_p", viewModel.uiState.value.registeredLogin)
    }

    @Test
    fun aSecondSubmitWhileSubmittingDoesNotSendAnotherRequest() = runTest {
        val viewModel = filledViewModel()

        viewModel.onSubmit()
        viewModel.onPasswordChanged("clave-de-prueba")
        viewModel.onPasswordConfirmationChanged("clave-de-prueba")
        viewModel.onSubmit()
        advanceUntilIdle()

        assertEquals(1, api.registerRequests.size)
    }

    @Test
    fun thePasswordsAreNotInTheStateToString() {
        val text = filledViewModel().uiState.value.toString()

        assertFalse("clave-de-prueba" in text, text)
    }
}
