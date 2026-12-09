@file:OptIn(ExperimentalCoroutinesApi::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.reservation.FakeReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.processPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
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

class MyReservationsViewModelTest {

    private val api = FakeReservationApiService()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun page(page: Int, totalPages: Int, vararg ids: String, catedraUpToDate: Boolean = true) =
        ApiResult.Success(processPage(page, totalPages, ids.toList(), catedraUpToDate))

    private fun http(status: Int, code: String?) = ApiResult.Failure(
        ApiError.Http(Service.TURNOS, status, code?.let { buildJsonObject { put("code", JsonPrimitive(it)) } }, null),
    )

    private val MyReservationsViewModel.ids get() = uiState.value.processes.map { it.id }

    @Test
    fun theFirstTimeItIsVisibleItAsksForPageZeroWithoutStatus() = runTest {
        api.myReservationsResponses += page(0, 1, "a", "b")
        val viewModel = MyReservationsViewModel(api)

        viewModel.onVisible()
        assertEquals(ReservationsLoading.FIRST_PAGE, viewModel.uiState.value.loading)
        runCurrent()

        assertEquals(listOf(emptyList<ProcessStatus>() to 0), api.myReservationsRequests)
        assertEquals(listOf("a", "b"), viewModel.ids)
        assertTrue(viewModel.uiState.value.loaded)
        assertNull(viewModel.uiState.value.loading)
        assertFalse(viewModel.uiState.value.canLoadMore)
    }

    @Test
    fun aFilterSendsItsGroupAndEmptiesTheList() = runTest {
        api.myReservationsResponses += page(0, 1, "a")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        api.myReservationsGate = CompletableDeferred()
        viewModel.onFilterSelected(ReservationFilter.FINISHED)

        // Mientras carga, nada del filtro anterior a la vista.
        assertEquals(emptyList(), viewModel.ids)
        assertFalse(viewModel.uiState.value.loaded)
        assertEquals(ReservationFilter.FINISHED, viewModel.uiState.value.filter)
        runCurrent()
        assertEquals(ReservationFilter.FINISHED.statuses to 0, api.myReservationsRequests.last())
    }

    @Test
    fun theSameFilterAgainAsksNothing() = runTest {
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        viewModel.onFilterSelected(ReservationFilter.ALL)
        runCurrent()

        assertEquals(1, api.myReservationsRequests.size)
    }

    @Test
    fun loadMoreAppendsTheNextPageAndDiscardsARepeatedId() = runTest {
        // 5a: entre las dos páginas entró un proceso nuevo y la página 1 repite el último de la 0.
        api.myReservationsResponses += page(0, 2, "a", "b")
        api.myReservationsResponses += page(1, 2, "b", "c")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.uiState.value.canLoadMore)

        viewModel.onLoadMore()
        assertEquals(ReservationsLoading.NEXT_PAGE, viewModel.uiState.value.loading)
        assertFalse(viewModel.uiState.value.canLoadMore)
        runCurrent()

        assertEquals(emptyList<ProcessStatus>() to 1, api.myReservationsRequests.last())
        assertEquals(listOf("a", "b", "c"), viewModel.ids)
        assertEquals(1, viewModel.uiState.value.page)
        // page + 1 < totalPages: 2 < 2 es falso.
        assertFalse(viewModel.uiState.value.canLoadMore)
    }

    @Test
    fun anEmptyPageThatArrivesEndsLoadMore() = runTest {
        // La lista se achicó entre páginas: la 1 llega vacía y con un total de una página.
        api.myReservationsResponses += page(0, 2, "a")
        api.myReservationsResponses += page(1, 1)
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        viewModel.onLoadMore()
        runCurrent()

        assertEquals(listOf("a"), viewModel.ids)
        assertFalse(viewModel.uiState.value.canLoadMore)
        assertFalse(viewModel.uiState.value.isEmptyResult)
    }

    @Test
    fun loadMoreWithoutPagesLeftAsksNothing() = runTest {
        api.myReservationsResponses += page(0, 1, "a")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        viewModel.onLoadMore()
        runCurrent()

        assertEquals(1, api.myReservationsRequests.size)
    }

    @Test
    fun aFilterChangeWithALoadInProgressWinsAndTheOldAnswerNeverArrives() = runTest {
        val oldGate = CompletableDeferred<Unit>()
        api.myReservationsGate = oldGate
        api.myReservationsResponses += page(0, 1, "old")
        api.myReservationsResponses += page(0, 1, "new")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        viewModel.onFilterSelected(ReservationFilter.CONFIRMED)
        runCurrent()
        oldGate.complete(Unit)
        runCurrent()

        assertEquals(listOf("new"), viewModel.ids)
        assertEquals(ReservationFilter.CONFIRMED, viewModel.uiState.value.filter)
        assertNull(viewModel.uiState.value.loading)
    }

    @Test
    fun becomingVisibleAgainReloadsFromPageZeroAndTheLoadedPagesAreLost() = runTest {
        api.myReservationsResponses += page(0, 2, "a")
        api.myReservationsResponses += page(1, 2, "b")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onFilterSelected(ReservationFilter.FINISHED)
        runCurrent()
        viewModel.onLoadMore()
        runCurrent()
        assertEquals(listOf("a", "b"), viewModel.ids)

        val gate = CompletableDeferred<Unit>()
        api.myReservationsGate = gate
        api.myReservationsResponses += page(0, 2, "z")
        viewModel.onVisible()
        runCurrent()
        // Mientras recarga, la lista anterior sigue a la vista.
        assertEquals(listOf("a", "b"), viewModel.ids)
        assertEquals(ReservationsLoading.FIRST_PAGE, viewModel.uiState.value.loading)

        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf("z"), viewModel.ids)
    }

    @Test
    fun theReloadKeepsTheFilterAndReplacesTheList() = runTest {
        api.myReservationsResponses += page(0, 2, "a")
        api.myReservationsResponses += page(1, 2, "b")
        api.myReservationsResponses += page(0, 2, "z")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onFilterSelected(ReservationFilter.FINISHED)
        runCurrent()
        viewModel.onLoadMore()
        runCurrent()

        viewModel.onVisible()
        runCurrent()

        assertEquals(ReservationFilter.FINISHED.statuses to 0, api.myReservationsRequests.last())
        assertEquals(listOf("z"), viewModel.ids)
        assertEquals(0, viewModel.uiState.value.page)
        assertTrue(viewModel.uiState.value.canLoadMore)
    }

    @Test
    fun becomingVisibleWithALoadInProgressLetsItFinish() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.myReservationsGate = gate
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        viewModel.onVisible()
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertEquals(1, api.myReservationsRequests.size)
        assertTrue(viewModel.uiState.value.loaded)
    }

    @Test
    fun becomingVisibleWithAnErrorInSightDoesNotRetryByItself() = runTest {
        api.myReservationsResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        assertEquals("El servicio de turnos no respondió", viewModel.uiState.value.errorMessage)

        viewModel.onVisible()
        runCurrent()

        assertEquals(1, api.myReservationsRequests.size)
        assertEquals(0, viewModel.uiState.value.failedPage)
    }

    @Test
    fun anExplicitRequestReloadsEvenWithAnErrorInSight() = runTest {
        api.myReservationsResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        api.myReservationsResponses += page(0, 1, "a")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        // Como al volver con "Ir a Mis reservas": primero se ve (no recarga por el error) y después el pedido.
        viewModel.onVisible()
        viewModel.onReloadRequested()
        runCurrent()

        assertEquals(2, api.myReservationsRequests.size)
        assertEquals(listOf("a"), viewModel.ids)
        assertNull(viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.failedPage)
    }

    @Test
    fun visibleAndThenTheExplicitRequestSendOneRequest() = runTest {
        api.myReservationsResponses += page(0, 1, "a")
        api.myReservationsResponses += page(0, 1, "a", "b")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        api.myReservationsGate = CompletableDeferred()
        viewModel.onVisible()
        runCurrent()
        // El pedido de la recarga ya salió y sigue en curso cuando llega el explícito.
        viewModel.onReloadRequested()
        runCurrent()

        assertEquals(2, api.myReservationsRequests.size)
    }

    @Test
    fun theExplicitRequestAndThenVisibleSendOneRequest() = runTest {
        api.myReservationsResponses += page(0, 1, "a")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()

        api.myReservationsGate = CompletableDeferred()
        viewModel.onReloadRequested()
        runCurrent()
        viewModel.onVisible()
        runCurrent()

        assertEquals(2, api.myReservationsRequests.size)
    }

    @Test
    fun theExplicitRequestAndVisibleWithAnErrorInSightSendOneRequestInEitherOrder() = runTest {
        for (requestFirst in listOf(true, false)) {
            api.myReservationsRequests.clear()
            api.myReservationsResponses += ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS))
            val viewModel = MyReservationsViewModel(api)
            viewModel.onVisible()
            runCurrent()

            api.myReservationsGate = CompletableDeferred()
            if (requestFirst) {
                viewModel.onReloadRequested()
                runCurrent()
                viewModel.onVisible()
            } else {
                viewModel.onVisible()
                runCurrent()
                viewModel.onReloadRequested()
            }
            runCurrent()

            assertEquals(2, api.myReservationsRequests.size, "pedido primero: $requestFirst")
            api.myReservationsGate = null
        }
    }

    @Test
    fun theExplicitRequestCancelsALoadMoreInProgress() = runTest {
        api.myReservationsResponses += page(0, 2, "a")
        api.myReservationsResponses += page(1, 2, "old")
        api.myReservationsResponses += page(0, 2, "z")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        val nextPageGate = CompletableDeferred<Unit>()
        api.myReservationsGate = nextPageGate
        viewModel.onLoadMore()
        runCurrent()

        viewModel.onReloadRequested()
        runCurrent()
        nextPageGate.complete(Unit)
        runCurrent()

        assertEquals(listOf(0, 1, 0), api.myReservationsRequests.map { it.second })
        assertEquals(listOf("z"), viewModel.ids)
        assertEquals(0, viewModel.uiState.value.page)
    }

    @Test
    fun theCatedraNoticeShowsWhenAPageCameNotUpToDateAndGoesWithTheNextReload() = runTest {
        api.myReservationsResponses += page(0, 2, "a")
        api.myReservationsResponses += page(1, 2, "b", catedraUpToDate = false)
        api.myReservationsResponses += page(0, 2, "a")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        assertFalse(viewModel.uiState.value.showCatedraNotice)

        viewModel.onLoadMore()
        runCurrent()
        // No es un error: la lista se muestra igual.
        assertTrue(viewModel.uiState.value.showCatedraNotice)
        assertEquals(listOf("a", "b"), viewModel.ids)
        assertNull(viewModel.uiState.value.errorMessage)

        viewModel.onVisible()
        runCurrent()
        assertFalse(viewModel.uiState.value.showCatedraNotice)
    }

    @Test
    fun aFirstPageNotUpToDateKeepsTheNoticeAfterAnUpToDateNextPage() = runTest {
        // Los procesos de la página 0 siguen a la vista con el estado local: el aviso no se va con "Cargar más".
        api.myReservationsResponses += page(0, 2, "a", catedraUpToDate = false)
        api.myReservationsResponses += page(1, 2, "b", catedraUpToDate = true)
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.uiState.value.showCatedraNotice)
        assertEquals(listOf("a"), viewModel.ids)

        viewModel.onLoadMore()
        runCurrent()

        assertTrue(viewModel.uiState.value.showCatedraNotice)
        assertEquals(listOf("a", "b"), viewModel.ids)
    }

    @Test
    fun anEmptyListWithAndWithoutFilter() = runTest {
        api.defaultMyReservations = { page(0, 0) }
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        assertTrue(viewModel.uiState.value.isEmptyResult)
        assertEquals("Todavía no tenés reservas", emptyListText(viewModel.uiState.value.filter))

        viewModel.onFilterSelected(ReservationFilter.IN_PROGRESS)
        assertFalse(viewModel.uiState.value.isEmptyResult)
        runCurrent()
        assertTrue(viewModel.uiState.value.isEmptyResult)
        assertEquals("No tenés reservas en este grupo", emptyListText(viewModel.uiState.value.filter))
    }

    @Test
    fun anUnknownStatusAndACancelledOneAskedAsConfirmedAreShownAsTheyCome() = runTest {
        api.myReservationsResponses += ApiResult.Success(
            processPage(0, 1, listOf("x"), status = ProcessStatus.UNKNOWN).let { page ->
                page.copy(processes = page.processes + processPage(0, 1, listOf("y"), status = ProcessStatus.CANCELLED).processes)
            },
        )
        val viewModel = MyReservationsViewModel(api)
        viewModel.onFilterSelected(ReservationFilter.CONFIRMED)
        runCurrent()

        val statuses = viewModel.uiState.value.processes.map { it.status }
        assertEquals(listOf(ProcessStatus.UNKNOWN, ProcessStatus.CANCELLED), statuses)
        assertEquals("Estado desconocido", reservationStatusLabel(statuses[0]))
        assertTrue(isInProgress(statuses[0]))

        viewModel.onProcessSelected("x")
        assertEquals("x", viewModel.uiState.value.openProcess)
    }

    @Test
    fun eachErrorOfTheTableGivesItsMessageAndRetryRepeatsThePageZero() = runTest {
        val cases = listOf(
            http(400, "VALIDATION_ERROR") to "No se pudo cargar la lista",
            ApiResult.Failure(ApiError.CouldNotConnect(Service.TURNOS)) to "No se pudo conectar con el servicio de turnos",
            ApiResult.Failure(ApiError.NoResponse(Service.TURNOS)) to "El servicio de turnos no respondió",
            http(503, "CATEDRA_UNAVAILABLE") to "El sistema de turnos de la cátedra no responde. Probá en un rato",
            http(500, "INTERNAL_ERROR") to "El servicio de turnos tuvo un error. Probá de nuevo",
            http(401, null) to null,
        )
        for ((failure, message) in cases) {
            api.myReservationsRequests.clear()
            api.myReservationsResponses += failure
            api.myReservationsResponses += page(0, 1, "a")
            val viewModel = MyReservationsViewModel(api)
            viewModel.onVisible()
            runCurrent()

            val state = viewModel.uiState.value
            assertEquals(message, state.errorMessage, failure.toString())
            // Una falla es una falla aunque no tenga mensaje (el 401).
            assertEquals(0, state.failedPage)
            assertFalse(state.loaded)
            assertFalse(state.isEmptyResult)

            viewModel.onRetry()
            runCurrent()
            assertEquals(listOf(0, 0), api.myReservationsRequests.map { it.second })
            assertEquals(listOf("a"), viewModel.ids)
        }
    }

    @Test
    fun aFailedLoadMoreKeepsTheListAndRetryAsksForThatPage() = runTest {
        api.myReservationsResponses += page(0, 2, "a")
        api.myReservationsResponses += ApiResult.Failure(ApiError.NoResponse(Service.TURNOS))
        api.myReservationsResponses += page(1, 2, "b")
        val viewModel = MyReservationsViewModel(api)
        viewModel.onVisible()
        runCurrent()
        viewModel.onLoadMore()
        runCurrent()

        assertEquals(listOf("a"), viewModel.ids)
        assertEquals(1, viewModel.uiState.value.failedPage)
        assertFalse(viewModel.uiState.value.canLoadMore)

        viewModel.onRetry()
        runCurrent()
        assertEquals(listOf(0, 1, 1), api.myReservationsRequests.map { it.second })
        assertEquals(listOf("a", "b"), viewModel.ids)
    }

    @Test
    fun openingAProcessIsAOneTimeEvent() = runTest {
        val viewModel = MyReservationsViewModel(api)

        viewModel.onProcessSelected("p1")
        assertEquals("p1", viewModel.uiState.value.openProcess)
        viewModel.onProcessOpened()
        assertNull(viewModel.uiState.value.openProcess)
    }
}
