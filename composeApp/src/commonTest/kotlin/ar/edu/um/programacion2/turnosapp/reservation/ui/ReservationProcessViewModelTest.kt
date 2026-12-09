@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.time.SchedulerClock
import ar.edu.um.programacion2.turnosapp.reservation.FakeReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class ReservationProcessViewModelTest {

    private val api = FakeReservationApiService()

    /** El instante en que se crea el ViewModel: el tiempo virtual 0. */
    private val start = Instant.parse("2026-12-08T03:30:00Z")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): ReservationProcessViewModel {
        api.now = { testScheduler.currentTime }
        return ReservationProcessViewModel("process-1", api, SchedulerClock(testScheduler, start))
    }

    /** Avanza hasta el instante virtual [at] (desde el inicio) y corre lo que toca en ese instante. */
    private fun TestScope.advanceTo(at: Duration) {
        advanceTimeBy(at.inWholeMilliseconds - testScheduler.currentTime)
        runCurrent()
    }

    private fun process(status: ProcessStatus, expiresAt: Instant? = start + 10.minutes) =
        ApiResult.Success(reservationProcess(status = status, expiresAt = expiresAt))

    private fun httpError(status: Int, code: String?) = ApiResult.Failure(
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null),
    )

    @Test
    fun itAsksWhenItBecomesVisibleAndThenEveryTwoSeconds() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()

        viewModel.onVisible()
        runCurrent()
        assertEquals(listOf(0L), api.processRequestTimes)
        assertEquals(ProcessStatus.PHONE_REQUESTED, viewModel.uiState.value.process?.status)

        advanceTo(6.seconds)
        assertEquals(listOf(0L, 2000L, 4000L, 6000L), api.processRequestTimes)
        viewModel.onHidden()
    }

    @Test
    fun itStopsAtConfirmedAndAtEveryFinalState() = runTest {
        for (final in listOf(ProcessStatus.CONFIRMED, ProcessStatus.CANCELLED, ProcessStatus.EXPIRED, ProcessStatus.INVALID, ProcessStatus.FAILED)) {
            api.processRequestTimes.clear()
            api.processResponses += process(ProcessStatus.PHONE_SUBMITTED)
            api.processResponses += process(final)
            val viewModel = viewModel()
            val from = testScheduler.currentTime

            viewModel.onVisible()
            advanceTimeBy(30_000)
            runCurrent()

            assertEquals(listOf(from, from + 2000), api.processRequestTimes, "$final")
            assertEquals(final, viewModel.uiState.value.process?.status)
            assertFalse(viewModel.uiState.value.showCountdown)
            // Volver a verse no consulta un proceso asentado.
            viewModel.onHidden()
            viewModel.onVisible()
            runCurrent()
            assertEquals(2, api.processRequestTimes.size, "$final")
        }
    }

    @Test
    fun anErrorShowsTheNoticeOfItsKindAndDoesNotStopThePolling() = runTest {
        api.processResponses += process(ProcessStatus.PHONE_REQUESTED)
        api.processResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        api.processResponses += ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
        api.processResponses += httpError(503, "SOMETHING")
        api.processResponses += httpError(403, null)
        api.processResponses += ApiResult.Failure(ApiError.Unreadable(Service.TURNOS))
        api.defaultProcess = { process(ProcessStatus.PHONE_SUBMITTED) }
        val viewModel = viewModel()

        viewModel.onVisible()
        // Una consulta cada 2 s: la del segundo 2k es la respuesta k de la lista.
        val expected = listOf(
            2.seconds to PollProblem.NO_CONNECTION,
            4.seconds to PollProblem.NO_CONNECTION,
            6.seconds to PollProblem.ERROR_RESPONSE,
            8.seconds to PollProblem.ERROR_RESPONSE,
            10.seconds to PollProblem.ERROR_RESPONSE,
        )
        for ((at, problem) in expected) {
            advanceTo(at)
            assertEquals(problem, viewModel.uiState.value.pollProblem, "a los $at")
            // El proceso anterior queda a la vista y no se corta.
            assertEquals(ProcessStatus.PHONE_REQUESTED, viewModel.uiState.value.process?.status)
            assertNull(viewModel.uiState.value.stop)
        }

        advanceTo(12.seconds)
        assertNull(viewModel.uiState.value.pollProblem)
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)
        viewModel.onHidden()
    }

    /** 3d: con expiresAt a los 10 min, el límite es el minuto 11; en el instante exacto todavía consulta. */
    @Test
    fun itCutsStrictlyAfterExpiresAtPlusOneMinuteAndSendsToMyReservations() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED, expiresAt = start + 10.minutes) }
        val viewModel = viewModel()

        viewModel.onVisible()
        advanceTo(11.minutes)
        assertEquals(11.minutes.inWholeMilliseconds, api.processRequestTimes.last())
        assertNull(viewModel.uiState.value.stop)

        advanceTo(11.minutes + 2.seconds)
        assertEquals(ProcessStop.TIMED_OUT, viewModel.uiState.value.stop)
        assertEquals(11.minutes.inWholeMilliseconds, api.processRequestTimes.last())
        assertFalse(viewModel.uiState.value.showCountdown)

        advanceTo(20.minutes)
        assertEquals(11.minutes.inWholeMilliseconds, api.processRequestTimes.last())
        // Una vez cortado, volver a verse no consulta.
        viewModel.onHidden()
        viewModel.onVisible()
        runCurrent()
        assertEquals(11.minutes.inWholeMilliseconds, api.processRequestTimes.last())
    }

    /**
     * Abierto desde Mis reservas (CU-09) un proceso intermedio cuyo `expiresAt` + 1 min ya pasó: consulta una sola vez,
     * muestra el turno y corta con "Ir a Mis reservas". La reconciliación de turnos es la que lo cierra.
     */
    @Test
    fun aProcessOpenedAfterItsCutAsksOnceAndStops() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED, expiresAt = start - 2.minutes) }
        val viewModel = viewModel()

        viewModel.onVisible()
        runCurrent()

        assertEquals(listOf(0L), api.processRequestTimes)
        assertEquals(ProcessStop.TIMED_OUT, viewModel.uiState.value.stop)
        assertEquals(ProcessStatus.PHONE_REQUESTED, viewModel.uiState.value.process?.status)
        assertFalse(viewModel.uiState.value.showCountdown)

        advanceTo(5.minutes)
        viewModel.onHidden()
        viewModel.onVisible()
        runCurrent()
        assertEquals(listOf(0L), api.processRequestTimes)
    }

    /** 3e: sin expiresAt, 12 minutos desde que se creó el ViewModel, aunque haya estado oculto 11. */
    @Test
    fun withoutExpiresAtItCutsTwelveMinutesAfterTheViewModelWasCreatedEvenAfterBeingHidden() = runTest {
        api.defaultProcess = { process(ProcessStatus.CREATING_HOLD, expiresAt = null) }
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()
        viewModel.onHidden()

        advanceTo(11.minutes)
        assertEquals(listOf(0L), api.processRequestTimes)
        viewModel.onVisible()
        runCurrent()
        assertEquals(11.minutes.inWholeMilliseconds, api.processRequestTimes.last())

        advanceTo(12.minutes)
        assertEquals(12.minutes.inWholeMilliseconds, api.processRequestTimes.last())
        assertNull(viewModel.uiState.value.stop)
        advanceTo(12.minutes + 2.seconds)
        assertEquals(ProcessStop.TIMED_OUT, viewModel.uiState.value.stop)
        assertEquals(12.minutes.inWholeMilliseconds, api.processRequestTimes.last())
    }

    @Test
    fun anUnknownStatusKeepsPollingUntilTheCut() = runTest {
        api.defaultProcess = { process(ProcessStatus.UNKNOWN, expiresAt = start + 10.minutes) }
        val viewModel = viewModel()

        viewModel.onVisible()
        advanceTo(10.minutes)
        assertNull(viewModel.uiState.value.stop)
        advanceTo(12.minutes)
        assertEquals(ProcessStop.TIMED_OUT, viewModel.uiState.value.stop)
    }

    @Test
    fun hidingPausesThePollingAndShowingAgainAsksAtOnce() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(2.seconds)
        viewModel.onHidden()

        advanceTo(40.seconds)
        assertEquals(listOf(0L, 2000L), api.processRequestTimes)

        viewModel.onVisible()
        runCurrent()
        assertEquals(listOf(0L, 2000L, 40_000L), api.processRequestTimes)
        advanceTo(42.seconds)
        assertEquals(42_000L, api.processRequestTimes.last())
        viewModel.onHidden()
    }

    /** Rotar es ocultarse y volver a verse en el momento: no agrega consultas ni deja dos en paralelo. */
    @Test
    fun rotatingDoesNotAddQueries() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(500.seconds / 1000)

        viewModel.onHidden()
        viewModel.onVisible()
        runCurrent()
        assertEquals(listOf(0L), api.processRequestTimes)

        advanceTo(2.seconds)
        assertEquals(listOf(0L, 2000L), api.processRequestTimes)
        // Un onVisible repetido con la consulta andando tampoco agrega otra.
        viewModel.onVisible()
        advanceTo(4.seconds)
        assertEquals(listOf(0L, 2000L, 4000L), api.processRequestTimes)
        viewModel.onHidden()
    }

    @Test
    fun aNotFoundStopsWithItsNoticeAndA401StopsWithoutOne() = runTest {
        api.processResponses += httpError(404, "RESERVATION_PROCESS_NOT_FOUND")
        val notFound = viewModel()
        notFound.onVisible()
        advanceTo(10.seconds)
        assertEquals(ProcessStop.NOT_FOUND, notFound.uiState.value.stop)
        assertEquals(1, api.processRequestTimes.size)

        api.processResponses += httpError(401, null)
        val expired = viewModel()
        expired.onVisible()
        advanceTo(20.seconds)
        assertEquals(ProcessStop.SESSION_ENDED, expired.uiState.value.stop)
        assertEquals(2, api.processRequestTimes.size)
    }

    /** La cuenta se calcula con el reloj cada segundo, llega a cero (3f) y nunca es negativa. */
    @Test
    fun theCountdownComesFromTheClockAndStaysAtZeroWhileThePollingGoesOn() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_SUBMITTED, expiresAt = start + 10.minutes) }
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()
        assertEquals(10.minutes, viewModel.uiState.value.remaining)

        advanceTo(1.seconds)
        assertEquals(10.minutes - 1.seconds, viewModel.uiState.value.remaining)
        advanceTo(9.minutes + 59.seconds)
        assertEquals(1.seconds, viewModel.uiState.value.remaining)
        assertFalse(viewModel.uiState.value.countdownOver)

        advanceTo(10.minutes + 30.seconds)
        assertEquals(Duration.ZERO, viewModel.uiState.value.remaining)
        assertTrue(viewModel.uiState.value.countdownOver)
        assertNull(viewModel.uiState.value.stop)
        assertEquals((10.minutes + 30.seconds).inWholeMilliseconds, api.processRequestTimes.last())
        viewModel.onHidden()
    }

    @Test
    fun theCountdownPausesWhileHidden() = runTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED, expiresAt = start + 10.minutes) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(3.seconds)
        viewModel.onHidden()
        val shown = viewModel.uiState.value.remaining

        advanceTo(1.minutes)
        assertEquals(shown, viewModel.uiState.value.remaining)
        viewModel.onVisible()
        runCurrent()
        assertEquals(9.minutes, viewModel.uiState.value.remaining)
        viewModel.onHidden()
    }
}
