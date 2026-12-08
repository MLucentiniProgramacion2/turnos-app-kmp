@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.time.FakeClock
import ar.edu.um.programacion2.turnosapp.reservation.FakeReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.availability
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class AvailabilityViewModelTest {

    private val api = FakeReservationApiService()

    /** Lunes 7/12 a las 22:18 en Mendoza: en UTC ya es el 8/12 (como en la medición del issue #9). */
    private val clock = FakeClock(Instant.parse("2026-12-08T01:18:00Z"))

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = AvailabilityViewModel(professionalId = 202, reservationApi = api, clock = clock)

    /** Un ViewModel ya mostrado, con la semana 0 cargada. */
    private fun TestScope.shownViewModel(): AvailabilityViewModel {
        val viewModel = viewModel()
        viewModel.onShown()
        advanceUntilIdle()
        return viewModel
    }

    private fun AvailabilityViewModel.goToWeek(index: Int, scope: TestScope) {
        repeat(index) {
            onNextWeek()
            scope.advanceUntilIdle()
        }
    }

    private fun lastRequestRange() = api.availabilityRequests.last().let { it.second to it.third }

    @Test
    fun theFirstAppearanceAsksForThisWeekFromTodayInMendozaNotInUtc() = runTest {
        val viewModel = viewModel()

        viewModel.onShown()
        assertTrue(viewModel.uiState.value.isLoading)
        advanceUntilIdle()

        val (professionalId, from, to) = api.availabilityRequests.single()
        assertEquals(202, professionalId)
        // En UTC es 8/12; en Mendoza, 7/12.
        assertEquals(LocalDate(2026, 12, 7), from)
        assertEquals(LocalDate(2026, 12, 13), to)
        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(7, state.days.size)
        assertEquals("Martin", state.professional?.firstName)
        assertFalse(state.canGoPrevious)
        assertTrue(state.canGoNext)
    }

    @Test
    fun nextAndPreviousAskForTheNeighbourWeeks() = runTest {
        val viewModel = shownViewModel()

        viewModel.onNextWeek()
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 12, 14) to LocalDate(2026, 12, 20), lastRequestRange())
        assertTrue(viewModel.uiState.value.canGoPrevious)

        viewModel.onPreviousWeek()
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 12, 7) to LocalDate(2026, 12, 13), lastRequestRange())
        assertEquals(3, api.availabilityRequests.size)
    }

    @Test
    fun theFirstWeekHasNoPreviousAndAskingForItSendsNothing() = runTest {
        val viewModel = shownViewModel()

        viewModel.onPreviousWeek()
        advanceUntilIdle()

        assertEquals(1, api.availabilityRequests.size)
        assertEquals(0, viewModel.uiState.value.week?.index)
    }

    @Test
    fun theLastWeekIsCutAtTodayPlusSixtyAndHasNoNext() = runTest {
        val viewModel = shownViewModel()

        viewModel.goToWeek(LAST_WEEK_INDEX, this)

        assertEquals(LocalDate(2027, 2, 1) to LocalDate(2027, 2, 5), lastRequestRange())
        assertFalse(viewModel.uiState.value.canGoNext)

        viewModel.onNextWeek()
        advanceUntilIdle()
        // No hay semana 9: no sale ningún pedido.
        assertEquals(LAST_WEEK_INDEX + 1, api.availabilityRequests.size)
        assertEquals(LAST_WEEK_INDEX, viewModel.uiState.value.week?.index)
    }

    @Test
    fun changingWeekQuicklyCancelsThePreviousRequestAndTheLastOneWins() = runTest {
        val viewModel = shownViewModel()
        val slowGate = CompletableDeferred<Unit>()
        api.availabilityGate = slowGate
        api.availabilityResponses += ApiResult.Success(availability(LocalDate(2026, 12, 14), status = DayStatus.AVAILABLE))
        viewModel.onNextWeek()
        runCurrent()

        api.availabilityResponses += ApiResult.Success(availability(LocalDate(2026, 12, 21), status = DayStatus.FULLY_BOOKED))
        viewModel.onNextWeek()
        advanceUntilIdle()
        // La respuesta de la semana 1 llega tarde: su corrutina ya está cancelada y no pisa la semana 2.
        slowGate.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(2, state.week?.index)
        assertEquals(LocalDate(2026, 12, 21), state.days.first().date)
        assertTrue(state.days.all { it.status == DayStatus.FULLY_BOOKED })
    }

    @Test
    fun afterMidnightTheSameWeekIsRecalculatedWithTheNewTodayAndNeverAsksForThePast() = runTest {
        val viewModel = shownViewModel()
        // Pasa la medianoche de Mendoza con la pantalla abierta: ahora es martes 8/12.
        clock.now = Instant.parse("2026-12-08T03:00:01Z")

        viewModel.onNextWeek()
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 12, 15) to LocalDate(2026, 12, 21), lastRequestRange())

        viewModel.onPreviousWeek()
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 12, 8) to LocalDate(2026, 12, 14), lastRequestRange())
    }

    @Test
    fun theNoFreeSlotsNoticeShowsOnlyWhenNoDayIsAvailable() = runTest {
        api.availabilityResponses += ApiResult.Success(availability(LocalDate(2026, 12, 7), status = DayStatus.FULLY_BOOKED))
        val viewModel = shownViewModel()
        assertTrue(viewModel.uiState.value.noFreeSlotsThisWeek)

        api.availabilityResponses += ApiResult.Success(
            availability(LocalDate(2026, 12, 14), status = DayStatus.NO_SCHEDULE, overrides = mapOf(3 to DayStatus.AVAILABLE)),
        )
        viewModel.onNextWeek()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.noFreeSlotsThisWeek)
    }

    @Test
    fun theNoticeIsNotShownWhileLoadingAnotherWeekOrWithAnError() = runTest {
        api.availabilityResponses += ApiResult.Success(availability(LocalDate(2026, 12, 7), status = DayStatus.NO_SCHEDULE))
        val viewModel = shownViewModel()
        assertTrue(viewModel.uiState.value.noFreeSlotsThisWeek)

        val gate = CompletableDeferred<Unit>()
        api.availabilityGate = gate
        api.availabilityResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        viewModel.onNextWeek()
        runCurrent()
        assertTrue(viewModel.uiState.value.isLoading)
        assertFalse(viewModel.uiState.value.noFreeSlotsThisWeek)
        assertTrue(viewModel.uiState.value.days.isEmpty())

        gate.complete(Unit)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.failure)
        assertFalse(viewModel.uiState.value.noFreeSlotsThisWeek)
    }

    @Test
    fun anErrorKeepsTheProfessionalAndRetryRepeatsTheSameWeek() = runTest {
        val viewModel = shownViewModel()
        api.availabilityResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        viewModel.onNextWeek()
        advanceUntilIdle()

        val failed = viewModel.uiState.value
        assertEquals(AvailabilityFailure("El servicio de turnos no respondió", AvailabilityAction.RETRY), failed.failure)
        assertTrue(failed.days.isEmpty())
        assertEquals("Martin", failed.professional?.firstName)

        viewModel.onRetry()
        advanceUntilIdle()
        assertEquals(LocalDate(2026, 12, 14) to LocalDate(2026, 12, 20), lastRequestRange())
        assertNull(viewModel.uiState.value.failure)
        assertEquals(7, viewModel.uiState.value.days.size)
    }

    // --- onShown(): los cuatro casos (CU-05, paso 6) ---

    @Test
    fun onShownTheFirstTimeLoadsWeekZero() = runTest {
        val viewModel = viewModel()
        viewModel.onShown()
        advanceUntilIdle()

        assertEquals(1, api.availabilityRequests.size)
        assertEquals(0, viewModel.uiState.value.week?.index)
    }

    @Test
    fun onShownAgainWithTheWeekLoadedReloadsTheWeekOnScreenKeepingItsDaysWhileLoading() = runTest {
        val viewModel = shownViewModel()
        viewModel.goToWeek(2, this)
        api.availabilityGate = CompletableDeferred()

        viewModel.onShown()
        runCurrent()

        assertEquals(4, api.availabilityRequests.size)
        assertEquals(LocalDate(2026, 12, 21) to LocalDate(2026, 12, 27), lastRequestRange())
        val reloading = viewModel.uiState.value
        assertTrue(reloading.isLoading)
        assertEquals(7, reloading.days.size)
        assertEquals(2, reloading.week?.index)
    }

    @Test
    fun onShownWithAnErrorOnScreenSendsNothing() = runTest {
        api.availabilityResponses += ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
        val viewModel = shownViewModel()
        val failure = viewModel.uiState.value.failure

        // Por ejemplo, rotar con el error a la vista: no es un reintento automático (DPA-06).
        viewModel.onShown()
        advanceUntilIdle()

        assertEquals(1, api.availabilityRequests.size)
        assertEquals(failure, viewModel.uiState.value.failure)
    }

    @Test
    fun onShownWithARequestInFlightLetsItFinishWithoutAnotherOne() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.availabilityGate = gate
        val viewModel = viewModel()
        viewModel.onShown()
        runCurrent()

        // Por ejemplo, rotar durante la primera carga.
        viewModel.onShown()
        runCurrent()
        assertEquals(1, api.availabilityRequests.size)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, api.availabilityRequests.size)
        assertEquals(7, viewModel.uiState.value.days.size)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun aSessionExpiredFailureHasNoMessageAndIsNotRetriedWhenShownAgain() = runTest {
        api.availabilityResponses += ApiResult.Failure(ApiError.Http(Service.TURNOS, 401, null, null))
        val viewModel = shownViewModel()

        assertEquals(AvailabilityFailure(null, AvailabilityAction.RETRY), viewModel.uiState.value.failure)
        viewModel.onShown()
        advanceUntilIdle()
        assertEquals(1, api.availabilityRequests.size)
    }

    @Test
    fun touchingASlotOpensItsSummaryOnceWithTheProfessionalOfTheLastAnswer() = runTest {
        val viewModel = shownViewModel()
        val tuesday = LocalDate(2026, 12, 8)

        viewModel.onSlotSelected(tuesday, Slot(LocalTime(11, 30), LocalTime(12, 0)))

        assertEquals(
            ChosenSlot(202, "Martin Rivas", "Cardiologia", tuesday, LocalTime(11, 30), LocalTime(12, 0)),
            viewModel.uiState.value.openConfirmation,
        )
        viewModel.onConfirmationOpened()
        assertNull(viewModel.uiState.value.openConfirmation)
    }

    @Test
    fun withoutAProfessionalYetASlotOpensNothing() = runTest {
        val viewModel = viewModel()

        viewModel.onSlotSelected(LocalDate(2026, 12, 8), Slot(LocalTime(11, 30), LocalTime(12, 0)))

        assertNull(viewModel.uiState.value.openConfirmation)
    }
}
