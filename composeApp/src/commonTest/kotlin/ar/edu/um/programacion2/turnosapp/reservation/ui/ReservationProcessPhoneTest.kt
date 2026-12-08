@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.time.SchedulerClock
import ar.edu.um.programacion2.turnosapp.reservation.FakeReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.PhoneRejection
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestResult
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** CU-08 en el ViewModel de CU-07: el envío del teléfono, su tabla de errores y su relación con la consulta. */
class ReservationProcessPhoneTest {

    private val api = FakeReservationApiService()

    /** El instante en que se crea el ViewModel: el tiempo virtual 0. */
    private val start = Instant.parse("2026-12-08T03:30:00Z")

    /** Un teléfono ficticio que cumple la regla de turnos. */
    private val phone = "2610000000"

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Los ViewModels del test, para pausarlos al final aunque falle una aserción. */
    private val created = mutableListOf<ReservationProcessViewModel>()

    private fun TestScope.viewModel(): ReservationProcessViewModel {
        api.now = { testScheduler.currentTime }
        return ReservationProcessViewModel("process-1", api, SchedulerClock(testScheduler, start)).also { created += it }
    }

    /**
     * `runTest` que pausa los ViewModels al terminar, también si el test falla. Una consulta que sigue (cada 2 s, en
     * el reloj virtual) no deja que el planificador quede libre, y un test que falla antes de pausarla quedaría colgado
     * en vez de fallar.
     */
    private fun runPhoneTest(body: suspend TestScope.() -> Unit): TestResult = runTest {
        try {
            body()
        } finally {
            created.forEach { it.onHidden() }
        }
    }

    private fun TestScope.advanceTo(at: Duration) {
        advanceTimeBy(at.inWholeMilliseconds - testScheduler.currentTime)
        runCurrent()
    }

    private fun process(status: ProcessStatus) =
        ApiResult.Success(reservationProcess(status = status, expiresAt = start + 10.minutes))

    private fun httpError(status: Int, code: String?) = ApiResult.Failure(
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null),
    )

    /** Escribe el teléfono y lo manda. */
    private fun ReservationProcessViewModel.send(text: String = phone) {
        onPhoneChanged(text)
        onSubmitPhone()
    }

    @Test
    fun thePhoneLeavesTheStateWhenSentThePollingPausesAndThe202ShowsTheProcess() = runPhoneTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(1.seconds)
        assertTrue(viewModel.uiState.value.showPhoneForm)
        assertTrue(viewModel.uiState.value.canLeave)

        val gate = CompletableDeferred<Unit>()
        api.phoneGate = gate
        viewModel.send()
        runCurrent()
        // Al mandar, no al terminar (DPA-10): el campo vacío y deshabilitado, "Enviar" con el indicador.
        with(viewModel.uiState.value) {
            assertEquals("", this.phone)
            assertTrue(isSubmittingPhone)
            assertTrue(showPhoneForm)
            assertFalse(canSubmitPhone)
            // Salir cancelaría el envío sin saber si llegó: la flecha "atrás" se deshabilita (3d).
            assertFalse(canLeave)
        }
        assertEquals(listOf(phone), api.phoneRequests)

        // Mientras se envía no se consulta: la consulta de los 2 s se canceló.
        advanceTo(10.seconds)
        assertEquals(listOf(0L), api.processRequestTimes)

        api.defaultProcess = { process(ProcessStatus.PHONE_SUBMITTED) }
        gate.complete(Unit)
        runCurrent()
        with(viewModel.uiState.value) {
            assertEquals(ProcessStatus.PHONE_SUBMITTED, process?.status)
            assertFalse(isSubmittingPhone)
            assertFalse(showPhoneForm)
            assertNull(phoneMessage)
            assertTrue(canLeave)
        }

        // Se reanuda a los 2 s de la respuesta del teléfono.
        advanceTo(11.seconds + 999.milliseconds)
        assertEquals(listOf(0L), api.processRequestTimes)
        advanceTo(12.seconds)
        assertEquals(listOf(0L, 12_000L), api.processRequestTimes)
        viewModel.onHidden()
    }

    /** Punto 8: una consulta en curso al mandar el teléfono no vuelve a mostrar el formulario cuando responde. */
    @Test
    fun aQueryInFlightWhenSendingIsDiscarded() = runPhoneTest {
        api.processResponses += process(ProcessStatus.PHONE_REQUESTED)
        api.defaultProcess = { process(ProcessStatus.PHONE_SUBMITTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(1.seconds)

        // La consulta de los 2 s queda en curso con la respuesta vieja.
        val queryGate = CompletableDeferred<Unit>()
        api.processGate = queryGate
        api.processResponses += process(ProcessStatus.PHONE_REQUESTED)
        advanceTo(2.seconds)
        assertEquals(2, api.processRequestTimes.size)

        viewModel.send()
        runCurrent()
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)

        queryGate.complete(Unit)
        runCurrent()
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)
        assertFalse(viewModel.uiState.value.showPhoneForm)
        viewModel.onHidden()
    }

    @Test
    fun anInvalidPhoneSendsNothingAndStaysWrittenToBeFixed() = runPhoneTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()

        viewModel.send("261abc0000")
        runCurrent()

        assertTrue(api.phoneRequests.isEmpty())
        assertEquals("261abc0000", viewModel.uiState.value.phone)
        assertEquals(INVALID_PHONE_TEXT, viewModel.uiState.value.phoneMessage)
        viewModel.onHidden()
    }

    @Test
    fun aRejectedPhoneBringsTheFormBackEmptyAndItCanBeSentAgain() = runPhoneTest {
        api.processResponses += process(ProcessStatus.PHONE_REQUESTED)
        val rejected = reservationProcess(status = ProcessStatus.PHONE_REJECTED, expiresAt = start + 10.minutes)
            .copy(rejection = PhoneRejection(reason = "INVALID_PHONE_NUMBER", message = "El telefono ingresado no es valido."))
        api.defaultProcess = { ApiResult.Success(rejected) }
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()

        viewModel.send()
        runCurrent()
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)

        // La cátedra lo rechaza por Kafka: la consulta siguiente lo trae, y el formulario vuelve vacío.
        advanceTo(2.seconds)
        with(viewModel.uiState.value) {
            assertEquals(ProcessStatus.PHONE_REJECTED, process?.status)
            assertTrue(showPhoneForm)
            assertEquals("", this.phone)
        }

        viewModel.send("0000000")
        runCurrent()
        assertEquals(listOf(phone, "0000000"), api.phoneRequests)
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)
        viewModel.onHidden()
    }

    /** Cada fila de la tabla de CU-08 en el ViewModel: el teléfono se fue, y el efecto de cada una. */
    @Test
    fun afterEveryFailureThePhoneIsGoneAndItsRowIsApplied() = runPhoneTest {
        val errors = listOf(
            httpError(400, "INVALID_PHONE_NUMBER"),
            httpError(400, "VALIDATION_ERROR"),
            httpError(409, "PHONE_NOT_REQUESTED"),
            httpError(409, "PHONE_ALREADY_SUBMITTED"),
            httpError(409, "RESERVATION_PROCESS_CLOSED"),
            httpError(409, "RESERVATION_EXPIRED"),
            httpError(404, "RESERVATION_PROCESS_NOT_FOUND"),
            httpError(503, "PHONE_SUBMISSION_UNCONFIRMED"),
            httpError(500, "INTERNAL_ERROR"),
            httpError(401, null),
            httpError(403, null),
            ApiResult.Failure(ApiError.NoResponse(Service.TURNOS)),
            ApiResult.Failure(ApiError.Unreadable(Service.TURNOS)),
            ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS)),
        )
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        for (error in errors) {
            val expected = phoneSubmitFailure(error.error)
            val viewModel = viewModel()
            viewModel.onVisible()
            runCurrent()
            val queriesBefore = api.processRequestTimes.size

            api.phoneResponses += error
            viewModel.send()
            runCurrent()

            val state = viewModel.uiState.value
            val label = "${error.error}"
            assertEquals("", state.phone, label)
            assertFalse(state.isSubmittingPhone, label)
            assertEquals(expected.message, state.phoneMessage, label)
            val queriesAfter = api.processRequestTimes.size - queriesBefore
            when (expected.effect) {
                PhoneFailureEffect.RESUME -> {
                    // Sigue como siempre: el formulario sigue al estado y la consulta sale a los 2 s.
                    assertTrue(state.showPhoneForm, label)
                    assertEquals(0, queriesAfter, label)
                    advanceTimeBy(2.seconds.inWholeMilliseconds)
                    runCurrent()
                    assertEquals(1, api.processRequestTimes.size - queriesBefore, label)
                }
                PhoneFailureEffect.REREAD -> assertEquals(1, queriesAfter, label)
                PhoneFailureEffect.DEADLINE_PASSED -> {
                    assertEquals(1, queriesAfter, label)
                    assertTrue(state.phoneDeadlinePassed, label)
                    assertFalse(viewModel.uiState.value.showPhoneForm, label)
                }
                PhoneFailureEffect.NOT_FOUND -> {
                    assertEquals(ProcessStop.NOT_FOUND, state.stop, label)
                    assertFalse(state.showPhoneForm, label)
                    advanceTimeBy(10.seconds.inWholeMilliseconds)
                    runCurrent()
                    assertEquals(0, api.processRequestTimes.size - queriesBefore, label)
                }
                PhoneFailureEffect.SESSION_ENDED -> assertEquals(ProcessStop.SESSION_ENDED, state.stop, label)
            }
            viewModel.onHidden()
        }
    }

    /** El resultado de un envío vale mientras el proceso siga en el mismo estado. */
    @Test
    fun theMessageOfAFailedSendGoesAwayWhenTheStatusChanges() = runPhoneTest {
        api.processResponses += process(ProcessStatus.PHONE_REQUESTED)
        api.processResponses += process(ProcessStatus.PHONE_REQUESTED)
        api.defaultProcess = { process(ProcessStatus.PHONE_SUBMITTED) }
        api.phoneResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()

        viewModel.send()
        runCurrent()
        val message = "No sabemos si llegó. Escribilo de nuevo para reenviarlo"
        assertEquals(message, viewModel.uiState.value.phoneMessage)

        advanceTo(2.seconds)
        assertEquals(message, viewModel.uiState.value.phoneMessage)
        // Había llegado: la consulta lo muestra antes de que haga falta reenviarlo.
        advanceTo(4.seconds)
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)
        assertNull(viewModel.uiState.value.phoneMessage)
        viewModel.onHidden()
    }

    /** Decisión 7c: con la cuenta en cero el formulario sigue; turnos confirma el vencimiento y desde ahí no vuelve. */
    @Test
    fun withTheCountdownAtZeroTheFormStaysUntilTurnosSaysItExpired() = runPhoneTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(10.minutes + 5.seconds)
        with(viewModel.uiState.value) {
            assertTrue(countdownOver)
            assertTrue(showPhoneForm)
            assertEquals(listOf(PHONE_COUNTDOWN_OVER_TEXT), timeNotices)
        }

        api.phoneResponses += httpError(409, "RESERVATION_EXPIRED")
        viewModel.send()
        runCurrent()
        with(viewModel.uiState.value) {
            assertTrue(phoneDeadlinePassed)
            assertFalse(showPhoneForm)
            assertFalse(showCountdown)
            assertEquals(listOf(PHONE_DEADLINE_PASSED_TEXT, COUNTDOWN_OVER_TEXT), timeNotices)
        }

        // Turnos no cierra el proceso por eso: sigue en PHONE_REQUESTED hasta el evento de vencimiento.
        advanceTo(10.minutes + 20.seconds)
        assertEquals(ProcessStatus.PHONE_REQUESTED, viewModel.uiState.value.process?.status)
        assertFalse(viewModel.uiState.value.showPhoneForm)

        api.defaultProcess = { process(ProcessStatus.EXPIRED) }
        advanceTo(10.minutes + 30.seconds)
        assertEquals(ProcessStatus.EXPIRED, viewModel.uiState.value.process?.status)
        assertEquals(emptyList(), viewModel.uiState.value.timeNotices)
        viewModel.onHidden()
    }

    /** Decisión 7c, reloj atrasado: la cuenta todavía muestra tiempo, pero turnos dice que venció. */
    @Test
    fun withTheClockBehindAnExpiredAnswerHidesTheFormForEver() = runPhoneTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        advanceTo(1.minutes)
        assertEquals(9.minutes, viewModel.uiState.value.remaining)

        api.phoneResponses += httpError(409, "RESERVATION_EXPIRED")
        viewModel.send()
        runCurrent()

        advanceTo(2.minutes)
        with(viewModel.uiState.value) {
            assertTrue(phoneDeadlinePassed)
            assertFalse(showPhoneForm)
            assertFalse(canSubmitPhone)
            assertFalse(showCountdown)
            assertEquals(listOf(PHONE_DEADLINE_PASSED_TEXT, COUNTDOWN_OVER_TEXT), timeNotices)
        }
        assertEquals(listOf(phone), api.phoneRequests)
        viewModel.onHidden()
    }

    /** Rotar o ir a segundo plano durante el envío no lo corta ni consulta; la consulta vuelve solo si se ve. */
    @Test
    fun hidingWhileSendingKeepsTheSendAndResumesOnlyWhenShown() = runPhoneTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()

        val gate = CompletableDeferred<Unit>()
        api.phoneGate = gate
        viewModel.send()
        runCurrent()
        // Rotar: se oculta y se vuelve a ver con el envío en curso. No consulta.
        viewModel.onHidden()
        viewModel.onVisible()
        advanceTo(5.seconds)
        assertEquals(listOf(0L), api.processRequestTimes)

        // A segundo plano antes de la respuesta: no consulta al terminar el envío.
        viewModel.onHidden()
        api.defaultProcess = { process(ProcessStatus.PHONE_SUBMITTED) }
        gate.complete(Unit)
        advanceTo(10.seconds)
        assertEquals(ProcessStatus.PHONE_SUBMITTED, viewModel.uiState.value.process?.status)
        assertEquals(listOf(0L), api.processRequestTimes)

        viewModel.onVisible()
        runCurrent()
        assertEquals(listOf(0L, 10_000L), api.processRequestTimes)
        viewModel.onHidden()
    }

    @Test
    fun thePhoneNeverGoesToTheToStringOfTheState() = runPhoneTest {
        api.defaultProcess = { process(ProcessStatus.PHONE_REQUESTED) }
        val viewModel = viewModel()
        viewModel.onVisible()
        runCurrent()
        viewModel.onPhoneChanged(phone)

        assertEquals(phone, viewModel.uiState.value.phone)
        assertFalse(phone in viewModel.uiState.value.toString())
        viewModel.onHidden()
    }
}
