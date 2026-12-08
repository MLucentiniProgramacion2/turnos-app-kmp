@file:OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.reservation.FakeReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

class ConfirmReservationViewModelTest {

    private val api = FakeReservationApiService()
    private val slot = ChosenSlot(
        professionalId = 202,
        professionalName = "Martin Rivas",
        categoryName = "Cardiologia",
        date = LocalDate(2027, 1, 12),
        startTime = LocalTime(11, 30),
        endTime = LocalTime(12, 0),
    )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = ConfirmReservationViewModel(slot, api)

    private fun conflict(code: String, processId: String? = null) = ApiResult.Failure(
        ApiError.Http(
            service = Service.TURNOS,
            status = 409,
            body = buildJsonObject {
                put("code", JsonPrimitive(code))
                if (processId != null) put("processId", JsonPrimitive(processId))
            },
            retryAfterSeconds = null,
        ),
    )

    @Test
    fun reservingSendsTheChosenSlotAndOpensTheNewProcessOnce() = runTest {
        // El 202 y el 200 llegan iguales al ViewModel: el proceso, nuevo o el que ya había para ese turno (4a).
        api.startResponses += ApiResult.Success(reservationProcess(id = "p-1"))
        val viewModel = viewModel()

        viewModel.onReserve()
        assertTrue(viewModel.uiState.value.isSubmitting)
        assertFalse(viewModel.uiState.value.canReserve)
        advanceUntilIdle()

        assertEquals(Triple(202L, LocalDate(2027, 1, 12), LocalTime(11, 30)), api.startRequests.single())
        assertEquals("p-1", viewModel.uiState.value.openProcess)
        assertFalse(viewModel.uiState.value.isSubmitting)
        // Hasta que la pantalla lo abre, "Reservar" no se puede volver a tocar.
        assertFalse(viewModel.uiState.value.canReserve)

        viewModel.onProcessOpened()
        assertNull(viewModel.uiState.value.openProcess)
    }

    @Test
    fun aDoubleTapSendsOneRequest() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.startGate = gate
        val viewModel = viewModel()

        viewModel.onReserve()
        runCurrent()
        viewModel.onReserve()
        runCurrent()
        assertEquals(1, api.startRequests.size)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("process-1", viewModel.uiState.value.openProcess)
        assertEquals(1, api.startRequests.size)
    }

    @Test
    fun aReservationInProgressOffersToViewThatProcessOrMyReservationsWithoutProcessId() = runTest {
        api.startResponses += conflict("RESERVATION_IN_PROGRESS", processId = "p-otro")
        val viewModel = viewModel()
        viewModel.onReserve()
        advanceUntilIdle()

        assertEquals(listOf<ConfirmAction>(ConfirmAction.ViewProcess("p-otro")), viewModel.uiState.value.failure?.actions)
        assertNull(viewModel.uiState.value.openProcess)

        api.startResponses += conflict("RESERVATION_IN_PROGRESS")
        viewModel.onReserve()
        advanceUntilIdle()
        assertEquals(listOf<ConfirmAction>(ConfirmAction.MyReservations), viewModel.uiState.value.failure?.actions)
    }

    @Test
    fun holdOutcomeUnknownOffersAnotherSlot() = runTest {
        api.startResponses += ApiResult.Failure(
            ApiError.Http(Service.TURNOS, 503, buildJsonObject { put("code", JsonPrimitive("HOLD_OUTCOME_UNKNOWN")) }, null),
        )
        val viewModel = viewModel()
        viewModel.onReserve()
        advanceUntilIdle()

        val failure = viewModel.uiState.value.failure
        assertEquals(listOf<ConfirmAction>(ConfirmAction.ChooseAnother), failure?.actions)
        assertTrue(failure?.message.orEmpty().startsWith("La cátedra no respondió"))
    }

    @Test
    fun withoutAnswerItSaysWeDoNotKnowAndRetryingSendsTheSameSlotAndOpensTheProcess() = runTest {
        api.startResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        val viewModel = viewModel()
        viewModel.onReserve()
        advanceUntilIdle()

        assertEquals(
            ConfirmFailure("No sabemos si la reserva se inició", listOf(ConfirmAction.Retry, ConfirmAction.MyReservations)),
            viewModel.uiState.value.failure,
        )
        assertTrue(viewModel.uiState.value.canReserve)

        // Reintentar: si la reserva se había iniciado, turnos devuelve ese proceso con 200 (4a, DPT-17).
        api.startResponses += ApiResult.Success(reservationProcess(id = "p-1"))
        viewModel.onReserve()
        assertNull(viewModel.uiState.value.failure)
        advanceUntilIdle()

        assertEquals(2, api.startRequests.size)
        assertEquals(api.startRequests[0], api.startRequests[1])
        assertEquals("p-1", viewModel.uiState.value.openProcess)
    }

    @Test
    fun withoutConnectionItSaysItWasNotReservedAndOffersRetry() = runTest {
        api.startResponses += ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
        val viewModel = viewModel()
        viewModel.onReserve()
        advanceUntilIdle()

        assertEquals(
            ConfirmFailure("No se pudo conectar con el servicio de turnos. No se reservó", listOf(ConfirmAction.Retry)),
            viewModel.uiState.value.failure,
        )
        // Nada se reintenta solo (DPA-06).
        advanceUntilIdle()
        assertEquals(1, api.startRequests.size)
    }

    @Test
    fun a401LeavesNoMessage() = runTest {
        api.startResponses += ApiResult.Failure(ApiError.Http(Service.TURNOS, 401, body = null, retryAfterSeconds = null))
        val viewModel = viewModel()
        viewModel.onReserve()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.failure?.message)
        assertNull(viewModel.uiState.value.openProcess)
    }
}
