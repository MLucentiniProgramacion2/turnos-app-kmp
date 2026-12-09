@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.time.SchedulerClock
import ar.edu.um.programacion2.turnosapp.reservation.FakeReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.reservationProcess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Cancelar una reserva (CU-10) desde la pantalla del proceso. */
class ReservationProcessCancelTest {

    private val api = FakeReservationApiService()
    private val start = Instant.parse("2026-12-08T03:30:00Z")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun process(status: ProcessStatus) = ApiResult.Success(reservationProcess(status = status))

    private fun httpError(status: Int, code: String?) = ApiResult.Failure(
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null),
    )

    /** Un ViewModel con el proceso ya leído en `CONFIRMED` (la consulta periódica ya cortó) y el diálogo abierto. */
    private fun TestScope.confirmedWithDialog(): ReservationProcessViewModel {
        api.now = { testScheduler.currentTime }
        api.defaultProcess = { process(ProcessStatus.CONFIRMED) }
        val viewModel = ReservationProcessViewModel("process-1", api, SchedulerClock(testScheduler, start))
        viewModel.onVisible()
        runCurrent()
        assertEquals(1, api.processRequestTimes.size)
        assertTrue(viewModel.uiState.value.canCancel)
        viewModel.onCancelRequested()
        assertTrue(viewModel.uiState.value.cancelDialogOpen)
        return viewModel
    }

    private val ReservationProcessViewModel.state get() = uiState.value

    @Test
    fun theButtonIsOnlyForAConfirmedProcessThatWasNotCut() = runTest {
        api.now = { testScheduler.currentTime }
        for (status in ProcessStatus.entries - ProcessStatus.CONFIRMED) {
            api.processResponses += process(status)
            val viewModel = ReservationProcessViewModel("process-1", api, SchedulerClock(testScheduler, start))
            viewModel.onVisible()
            runCurrent()
            assertFalse(viewModel.state.canCancel, "$status")
            viewModel.onCancelRequested()
            assertFalse(viewModel.state.cancelDialogOpen, "$status")
            viewModel.onHidden()
        }
        assertEquals(ReservationProcessUiState(stop = ProcessStop.NOT_FOUND).canCancel, false)
        assertTrue(api.cancelRequests.isEmpty())
    }

    @Test
    fun aSuccessfulCancelShowsTheCancelledProcessAndTheReasonLeavesTheStateWhenSent() = runTest {
        val viewModel = confirmedWithDialog()
        viewModel.onReasonChanged("Me surgió un viaje")
        val gate = CompletableDeferred<Unit>()
        api.cancelGate = gate

        viewModel.onCancelConfirmed()
        runCurrent()

        // Mientras se manda: el motivo ya no está (DPA-10), el diálogo sigue y no se puede salir.
        assertEquals(listOf<String?>("Me surgió un viaje"), api.cancelRequests)
        assertEquals("", viewModel.state.reason)
        assertTrue(viewModel.state.isCancelling)
        assertTrue(viewModel.state.cancelDialogOpen)
        assertFalse(viewModel.state.canLeave)
        assertFalse(viewModel.state.canConfirmCancel)
        // Volver y escribir no hacen nada con un envío en curso.
        viewModel.onCancelDismissed()
        viewModel.onReasonChanged("otro")
        assertTrue(viewModel.state.cancelDialogOpen)
        assertEquals("", viewModel.state.reason)

        gate.complete(Unit)
        runCurrent()
        assertEquals(ProcessStatus.CANCELLED, viewModel.state.process?.status)
        assertFalse(viewModel.state.cancelDialogOpen)
        assertFalse(viewModel.state.isCancelling)
        assertTrue(viewModel.state.canLeave)
        assertFalse(viewModel.state.canCancel)
        assertNull(viewModel.state.cancelMessage)
        // Sin relectura ni consulta periódica.
        assertEquals(1, api.processRequestTimes.size)
    }

    @Test
    fun anAlreadyCancelledAnswerIsTheSameSuccess() = runTest {
        // Idempotente: algo ya cancelado (o el evento de la cátedra antes) responde 200 con su estado.
        api.cancelResponses += process(ProcessStatus.CANCELLED)
        val viewModel = confirmedWithDialog()

        viewModel.onCancelConfirmed()
        runCurrent()

        assertEquals(listOf<String?>(""), api.cancelRequests)
        assertEquals(ProcessStatus.CANCELLED, viewModel.state.process?.status)
        assertFalse(viewModel.state.cancelDialogOpen)
    }

    @Test
    fun catedraUnavailableSaysItWasNotCancelledAndUnknownSaysItMayHaveBeen() = runTest {
        val cases = listOf(
            httpError(503, "CATEDRA_UNAVAILABLE") to ("La cátedra no responde. La reserva no se canceló" to false),
            httpError(503, "CANCELLATION_OUTCOME_UNKNOWN") to
                ("La cátedra no respondió. Puede que se haya cancelado" to true),
            ApiResult.Failure(ApiError.NoResponse(Service.TURNOS)) to
                ("El servicio de turnos no respondió. Puede que se haya cancelado" to true),
            ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS)) to
                ("No se pudo conectar con el servicio de turnos. La reserva no se canceló" to false),
        )
        for ((failure, expected) in cases) {
            api.processRequestTimes.clear()
            api.cancelResponses += failure
            val viewModel = confirmedWithDialog()

            viewModel.onCancelConfirmed()
            runCurrent()

            val state = viewModel.state
            assertEquals(expected.first, state.cancelMessage, "$failure")
            assertEquals(expected.second, state.cancelUncertain, "$failure")
            // El diálogo sigue, con "Reintentar"; sin relectura sola (DPA-07).
            assertTrue(state.cancelDialogOpen)
            assertTrue(state.canConfirmCancel)
            assertEquals(1, api.processRequestTimes.size, "$failure")
            assertEquals(ProcessStatus.CONFIRMED, state.process?.status)
            viewModel.onHidden()
        }
    }

    @Test
    fun retryIsTheSameRequestAndWithoutReasonIfItWasNotWrittenAgain() = runTest {
        api.cancelResponses += httpError(503, "CANCELLATION_OUTCOME_UNKNOWN")
        val viewModel = confirmedWithDialog()
        viewModel.onReasonChanged("motivo")
        viewModel.onCancelConfirmed()
        runCurrent()
        // Ajuste 2 de D3: el motivo se borró al enviar.
        assertTrue(viewModel.state.reasonCleared)
        assertEquals("", viewModel.state.reason)

        viewModel.onCancelConfirmed()
        runCurrent()

        assertEquals(listOf<String?>("motivo", ""), api.cancelRequests)
        assertEquals(ProcessStatus.CANCELLED, viewModel.state.process?.status)
        assertFalse(viewModel.state.cancelUncertain)
        assertNull(viewModel.state.cancelMessage)
    }

    @Test
    fun theReasonClearedNoticeOnlyWithAReasonAndItGoesWhenTypingSendingOrClosing() = runTest {
        // Sin motivo (o en blanco), no hay nada que avisar.
        api.cancelResponses += httpError(503, "CATEDRA_UNAVAILABLE")
        val viewModel = confirmedWithDialog()
        viewModel.onReasonChanged("   ")
        viewModel.onCancelConfirmed()
        runCurrent()
        assertFalse(viewModel.state.reasonCleared)

        // Con motivo: aparece, y se va al escribir.
        api.cancelResponses += httpError(503, "CATEDRA_UNAVAILABLE")
        viewModel.onReasonChanged("motivo")
        viewModel.onCancelConfirmed()
        runCurrent()
        assertTrue(viewModel.state.reasonCleared)
        viewModel.onReasonChanged("m")
        assertFalse(viewModel.state.reasonCleared)

        // Al mandar.
        api.cancelResponses += httpError(503, "CATEDRA_UNAVAILABLE")
        viewModel.onCancelConfirmed()
        assertFalse(viewModel.state.reasonCleared)
        runCurrent()
        assertTrue(viewModel.state.reasonCleared)

        // Al cerrar: el diálogo se va con el motivo, el aviso y el mensaje de "no se canceló".
        viewModel.onCancelDismissed()
        assertFalse(viewModel.state.cancelDialogOpen)
        assertFalse(viewModel.state.reasonCleared)
        assertNull(viewModel.state.cancelMessage)
        assertEquals("", viewModel.state.reason)

        // Un 409, que cierra el diálogo, no lo muestra.
        viewModel.onCancelRequested()
        api.cancelResponses += httpError(409, "RESERVATION_NOT_CANCELLABLE")
        viewModel.onReasonChanged("motivo")
        viewModel.onCancelConfirmed()
        runCurrent()
        assertFalse(viewModel.state.reasonCleared)
    }

    @Test
    fun notCancellableClosesTheDialogAndRereadsOnce() = runTest {
        api.cancelResponses += httpError(409, "RESERVATION_NOT_CANCELLABLE")
        val viewModel = confirmedWithDialog()
        api.processResponses += process(ProcessStatus.EXPIRED)

        viewModel.onCancelConfirmed()
        runCurrent()

        assertFalse(viewModel.state.cancelDialogOpen)
        assertEquals(2, api.processRequestTimes.size)
        assertEquals(ProcessStatus.EXPIRED, viewModel.state.process?.status)
        assertEquals(NOT_CANCELLABLE_TEXT, viewModel.state.cancelMessage)
        assertFalse(viewModel.state.cancelUncertain)
        assertFalse(viewModel.state.showRefresh)
        assertFalse(viewModel.state.canCancel)
        // Ya no figura confirmada: no hay discrepancia que mandar a revisar.
        assertFalse(viewModel.state.showMyReservations)
    }

    @Test
    fun notCancellableAndStillConfirmedAddsCheckMyReservations() = runTest {
        api.cancelResponses += httpError(409, "RESERVATION_NOT_CANCELLABLE")
        val viewModel = confirmedWithDialog()
        val gate = CompletableDeferred<Unit>()
        api.processGate = gate

        viewModel.onCancelConfirmed()
        runCurrent()
        // Mientras relee, todavía no se sabe si sigue confirmada.
        assertTrue(viewModel.state.notCancellable)
        assertTrue(viewModel.state.isRefreshing)
        assertFalse(viewModel.state.showMyReservations)

        gate.complete(Unit)
        runCurrent()
        assertEquals(ProcessStatus.CONFIRMED, viewModel.state.process?.status)
        assertEquals(NOT_CANCELLABLE_STILL_CONFIRMED_TEXT, viewModel.state.cancelMessage)
        assertFalse(viewModel.state.stillConfirmed)
        // La discrepancia la corrige Mis reservas: "Ir a Mis reservas" (el pedido explícito de CU-09).
        assertTrue(viewModel.state.showMyReservations)
        assertFalse(viewModel.state.cancelUncertain)

        // Se va con lo mismo que el mensaje: al abrir el diálogo otra vez.
        viewModel.onCancelRequested()
        assertFalse(viewModel.state.notCancellable)
        assertNull(viewModel.state.cancelMessage)
        assertFalse(viewModel.state.showMyReservations)
    }

    @Test
    fun anotherCancelRemovesTheNotCancellableMark() = runTest {
        api.cancelResponses += httpError(409, "RESERVATION_NOT_CANCELLABLE")
        val viewModel = confirmedWithDialog()
        viewModel.onCancelConfirmed()
        runCurrent()
        assertTrue(viewModel.state.notCancellable)

        viewModel.onCancelRequested()
        api.cancelGate = CompletableDeferred()
        viewModel.onCancelConfirmed()

        assertFalse(viewModel.state.notCancellable)
        assertTrue("notCancellable=false" in viewModel.state.toString(), viewModel.state.toString())
    }

    @Test
    fun anUncertainOutcomeAndARereadThatStillShowsConfirmed() = runTest {
        // Ajuste 1 de D3, con "Actualizar" desde el diálogo.
        api.cancelResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        val viewModel = confirmedWithDialog()
        viewModel.onCancelConfirmed()
        runCurrent()
        assertTrue(viewModel.state.cancelUncertain)

        viewModel.onRefresh()
        assertFalse(viewModel.state.cancelDialogOpen)
        assertTrue(viewModel.state.isRefreshing)
        runCurrent()

        assertEquals(2, api.processRequestTimes.size)
        assertTrue(viewModel.state.stillConfirmed)
        assertNull(viewModel.state.cancelMessage)
        // "Cancelar reserva", "Actualizar" e "Ir a Mis reservas" siguen.
        assertTrue(viewModel.state.canCancel)
        assertTrue(viewModel.state.showRefresh)
        assertTrue(viewModel.state.showMyReservations)

        // Otra relectura, ya cancelada: se van el aviso y la marca.
        api.processResponses += process(ProcessStatus.CANCELLED)
        viewModel.onRefresh()
        runCurrent()
        assertEquals(ProcessStatus.CANCELLED, viewModel.state.process?.status)
        assertFalse(viewModel.state.stillConfirmed)
        assertFalse(viewModel.state.cancelUncertain)
        assertFalse(viewModel.state.showRefresh)
        assertFalse(viewModel.state.showMyReservations)
    }

    @Test
    fun anErrorTheTableDoesNotKnowRereadsAndIsUncertain() = runTest {
        val failures = listOf(httpError(500, "INTERNAL_ERROR"), httpError(502, "UPSTREAM_INVALID_RESPONSE"), httpError(503, "X"))
        for (failure in failures) {
            api.processRequestTimes.clear()
            api.cancelResponses += failure
            val viewModel = confirmedWithDialog()

            viewModel.onCancelConfirmed()
            runCurrent()

            assertFalse(viewModel.state.cancelDialogOpen, "$failure")
            assertEquals(2, api.processRequestTimes.size, "$failure")
            assertTrue(viewModel.state.stillConfirmed, "$failure")
            assertTrue(viewModel.state.cancelUncertain, "$failure")
            viewModel.onHidden()
        }
    }

    @Test
    fun anotherCancelRemovesTheStillConfirmedNotice() = runTest {
        api.cancelResponses += httpError(500, "INTERNAL_ERROR")
        val viewModel = confirmedWithDialog()
        viewModel.onCancelConfirmed()
        runCurrent()
        assertTrue(viewModel.state.stillConfirmed)

        viewModel.onCancelRequested()
        // Abrir el diálogo no lo saca: lo saca mandar.
        assertTrue(viewModel.state.stillConfirmed)
        api.cancelGate = CompletableDeferred()
        viewModel.onCancelConfirmed()
        assertFalse(viewModel.state.stillConfirmed)
        assertFalse(viewModel.state.cancelUncertain)
    }

    @Test
    fun closingAfterAnUncertainOutcomeKeepsTheMessageWithRefresh() = runTest {
        api.cancelResponses += httpError(503, "CANCELLATION_OUTCOME_UNKNOWN")
        val viewModel = confirmedWithDialog()
        viewModel.onCancelConfirmed()
        runCurrent()

        viewModel.onCancelDismissed()

        assertFalse(viewModel.state.cancelDialogOpen)
        assertEquals("La cátedra no respondió. Puede que se haya cancelado", viewModel.state.cancelMessage)
        assertTrue(viewModel.state.showRefresh)
        // "Actualizar" relee solo lo local; Mis reservas converge con la cátedra.
        assertTrue(viewModel.state.showMyReservations)
    }

    @Test
    fun closingAfterItWasNotCancelledLeavesNothing() = runTest {
        api.cancelResponses += httpError(503, "CATEDRA_UNAVAILABLE")
        val viewModel = confirmedWithDialog()
        viewModel.onCancelConfirmed()
        runCurrent()
        // Con el diálogo abierto, el mensaje se ve adentro: afuera no hay botones.
        assertFalse(viewModel.state.showMyReservations)

        viewModel.onCancelDismissed()

        assertNull(viewModel.state.cancelMessage)
        assertFalse(viewModel.state.showRefresh)
        assertFalse(viewModel.state.showMyReservations)
        assertTrue(viewModel.state.canCancel)
    }

    @Test
    fun aFailedRereadShowsItsMessageAndRefreshStays() = runTest {
        api.cancelResponses += httpError(409, "RESERVATION_NOT_CANCELLABLE")
        val viewModel = confirmedWithDialog()
        api.processResponses += ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))

        viewModel.onCancelConfirmed()
        runCurrent()

        assertEquals(NOT_CANCELLABLE_TEXT, viewModel.state.cancelMessage)
        assertEquals("No se pudo conectar con el servicio de turnos", viewModel.state.refreshMessage)
        assertTrue(viewModel.state.showRefresh)
        assertFalse(viewModel.state.isRefreshing)
    }

    @Test
    fun notFoundAndSessionEndedStop() = runTest {
        for ((failure, stop) in listOf(
            httpError(404, "RESERVATION_PROCESS_NOT_FOUND") to ProcessStop.NOT_FOUND,
            httpError(401, null) to ProcessStop.SESSION_ENDED,
        )) {
            api.processRequestTimes.clear()
            api.cancelResponses += failure
            val viewModel = confirmedWithDialog()

            viewModel.onCancelConfirmed()
            runCurrent()

            assertEquals(stop, viewModel.state.stop)
            assertFalse(viewModel.state.cancelDialogOpen)
            assertFalse(viewModel.state.canCancel)
            assertNull(viewModel.state.cancelMessage)
            viewModel.onHidden()
        }
    }

    @Test
    fun aRereadInProgressDoesNotOverwriteTheCancel() = runTest {
        api.cancelResponses += httpError(503, "CANCELLATION_OUTCOME_UNKNOWN")
        val viewModel = confirmedWithDialog()
        viewModel.onCancelConfirmed()
        runCurrent()
        val refreshGate = CompletableDeferred<Unit>()
        api.processGate = refreshGate
        viewModel.onRefresh()
        runCurrent()

        // Mientras relee, el usuario vuelve a cancelar y sale bien.
        viewModel.onCancelRequested()
        viewModel.onCancelConfirmed()
        runCurrent()
        refreshGate.complete(Unit)
        runCurrent()

        assertEquals(ProcessStatus.CANCELLED, viewModel.state.process?.status)
        assertFalse(viewModel.state.isRefreshing)
        assertFalse(viewModel.state.stillConfirmed)
    }

    @Test
    fun theReasonIsCutAt500WithoutSplittingAnEmoji() = runTest {
        val viewModel = confirmedWithDialog()
        val emoji = "😀"

        viewModel.onReasonChanged("a".repeat(600))
        assertEquals(500, viewModel.state.reason.length)
        viewModel.onReasonChanged("a".repeat(499) + emoji)
        assertEquals("a".repeat(499), viewModel.state.reason)
    }

    @Test
    fun theReasonNeverGoesToToString() = runTest {
        val viewModel = confirmedWithDialog()
        viewModel.onReasonChanged("motivo secreto")

        val text = viewModel.state.toString()
        assertFalse("secreto" in text, text)
        assertTrue("reason=***" in text, text)
    }
}
