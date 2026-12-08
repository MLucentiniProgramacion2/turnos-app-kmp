package ar.edu.um.programacion2.turnosapp.catalog.ui

import ar.edu.um.programacion2.turnosapp.catalog.FakeCatalogApiService
import ar.edu.um.programacion2.turnosapp.catalog.category
import ar.edu.um.programacion2.turnosapp.catalog.network.model.CategoryList
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalQuery
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Weekday
import ar.edu.um.programacion2.turnosapp.catalog.page
import ar.edu.um.programacion2.turnosapp.catalog.professional
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val api = FakeCatalogApiService()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun success(version: Long, page: Int, totalPages: Int, ids: LongRange) =
        ApiResult.Success(page(version, page, totalPages, ids))

    /** Un ViewModel ya abierto, con la carga inicial terminada. */
    private fun TestScope.openedViewModel(): SearchViewModel {
        val viewModel = SearchViewModel(api)
        viewModel.onOpened()
        advanceUntilIdle()
        return viewModel
    }

    private fun SearchViewModel.ids() = uiState.value.professionals.map { it.id }

    @Test
    fun whenOpenedItLoadsTheCategoriesSortedAndTheFirstPageWithoutFilters() = runTest {
        api.categoriesResult = ApiResult.Success(
            CategoryList(1, listOf(category(1, "Pediatría"), category(2, "Cardiología"), category(3, "clínica", enabled = false))),
        )
        api.defaultSearchResult = success(version = 4, page = 0, totalPages = 1, ids = 1L..3L)
        val viewModel = SearchViewModel(api)

        viewModel.onOpened()
        assertTrue(viewModel.uiState.value.categoriesLoading)
        assertEquals(SearchLoading.FIRST_PAGE, viewModel.uiState.value.loading)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(listOf(2L, 3L, 1L), state.categories.map { it.id })
        assertEquals(listOf(ProfessionalQuery() to 0), api.searchRequests)
        assertEquals(SearchFilters(), state.applied)
        assertEquals(listOf(1L, 2L, 3L), viewModel.ids())
        assertEquals(0, state.page)
        assertEquals(4L, state.catalogVersion)
        assertNull(state.loading)
        assertFalse(state.canLoadMore, "una sola página")
        assertFalse(state.isEmptyResult)
    }

    @Test
    fun comingBackToTheTabDoesNotLoadAgainNotEvenAfterAFailure() = runTest {
        api.categoriesResult = ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO))
        api.defaultSearchResult = ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO))
        val viewModel = openedViewModel()

        viewModel.onOpened() // volvió a la pestaña
        advanceUntilIdle()

        assertEquals(1, api.categoriesCalls)
        assertEquals(1, api.searchRequests.size)
        assertEquals("No se pudo conectar con el servicio de catálogo", viewModel.uiState.value.searchError)
        assertEquals("No se pudo conectar con el servicio de catálogo", viewModel.uiState.value.categoriesError)
    }

    @Test
    fun ifTheCategoriesFailTheSearchStillWorksAndTheyCanBeRetried() = runTest {
        api.categoriesResult = ApiResult.Failure(ApiError.NoResponse(Service.CATALOGO))
        val viewModel = openedViewModel()

        assertEquals("El servicio de catálogo no respondió", viewModel.uiState.value.categoriesError)
        assertTrue(viewModel.uiState.value.categories.isEmpty())
        assertEquals(listOf(1L, 2L, 3L), viewModel.ids(), "la búsqueda anda sin el filtro de categoría (1a)")

        api.categoriesResult = ApiResult.Success(CategoryList(1, listOf(category(5, "Cardiología"))))
        viewModel.onRetryCategories()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.categoriesError)
        assertEquals(listOf(5L), viewModel.uiState.value.categories.map { it.id })
        assertEquals(2, api.categoriesCalls)
    }

    @Test
    fun aSearchWithFiltersSendsThemAndReplacesTheList() = runTest {
        val viewModel = openedViewModel()
        api.defaultSearchResult = success(version = 1, page = 0, totalPages = 1, ids = 50L..51L)

        viewModel.onCategorySelected(3)
        viewModel.onNameChanged("  ana pe ")
        viewModel.onStatusSelected(StatusFilter.DISABLED)
        viewModel.onDaySelected(Weekday.TUESDAY)
        viewModel.onFromSelected("08:00")
        viewModel.onToSelected("12:00")
        viewModel.onSearch()
        advanceUntilIdle()

        assertEquals(ProfessionalQuery(3, "ana pe", false, Weekday.TUESDAY, "08:00", "12:00") to 0, api.searchRequests.last())
        assertEquals(listOf(50L, 51L), viewModel.ids(), "reemplaza, no agrega")
        assertEquals(viewModel.uiState.value.draft, viewModel.uiState.value.applied)
    }

    @Test
    fun loadMoreAppendsTheNextPageAndDisappearsOnTheLastOne() = runTest {
        api.searchResponses += success(version = 2, page = 0, totalPages = 2, ids = 1L..20L)
        api.searchResponses += success(version = 2, page = 1, totalPages = 2, ids = 21L..25L)
        val viewModel = openedViewModel()
        assertTrue(viewModel.uiState.value.canLoadMore)

        viewModel.onLoadMore()
        assertEquals(SearchLoading.NEXT_PAGE, viewModel.uiState.value.loading)
        assertFalse(viewModel.uiState.value.canLoadMore, "no se pide la misma página dos veces")
        advanceUntilIdle()

        assertEquals((1L..25L).toList(), viewModel.ids())
        assertEquals(1, viewModel.uiState.value.page)
        assertFalse(viewModel.uiState.value.canLoadMore, "page + 1 == totalPages")
        assertEquals(listOf(ProfessionalQuery() to 0, ProfessionalQuery() to 1), api.searchRequests)

        viewModel.onLoadMore() // sin páginas, no hace nada
        advanceUntilIdle()
        assertEquals(2, api.searchRequests.size)
    }

    @Test
    fun loadMoreUsesTheFiltersOfTheLastSearchNotTheOnesBeingEdited() = runTest {
        api.searchResponses += success(version = 2, page = 0, totalPages = 2, ids = 1L..20L)
        api.searchResponses += success(version = 2, page = 1, totalPages = 2, ids = 21L..22L)
        val viewModel = openedViewModel()

        viewModel.onNameChanged("otro nombre")
        viewModel.onStatusSelected(StatusFilter.DISABLED)
        viewModel.onLoadMore()
        advanceUntilIdle()

        assertEquals(ProfessionalQuery() to 1, api.searchRequests.last())
        assertEquals(SearchFilters(), viewModel.uiState.value.applied)
        assertEquals("otro nombre", viewModel.uiState.value.draft.name, "lo editado se conserva")
    }

    @Test
    fun anInvalidTimeRangeShowsTheErrorAndSendsNothing() = runTest {
        val viewModel = openedViewModel()

        viewModel.onDaySelected(Weekday.MONDAY)
        viewModel.onFromSelected("12:00")
        viewModel.onToSelected("10:00")

        assertEquals("\"Desde\" tiene que ser anterior a \"hasta\"", viewModel.uiState.value.timeRangeError)
        assertFalse(viewModel.uiState.value.canSearch)
        viewModel.onSearch()
        advanceUntilIdle()
        assertEquals(1, api.searchRequests.size, "solo la carga inicial")

        viewModel.onToSelected("12:30")
        assertNull(viewModel.uiState.value.timeRangeError)
        viewModel.onSearch()
        advanceUntilIdle()
        assertEquals(ProfessionalQuery(day = Weekday.MONDAY, from = "12:00", to = "12:30") to 0, api.searchRequests.last())
    }

    @Test
    fun removingTheDayClearsTheTimeRange() = runTest {
        val viewModel = openedViewModel()
        viewModel.onDaySelected(Weekday.THURSDAY)
        viewModel.onFromSelected("08:00")
        viewModel.onToSelected("12:00")

        viewModel.onDaySelected(null)

        assertEquals(SearchFilters(), viewModel.uiState.value.draft)
        assertNull(viewModel.uiState.value.timeRangeError)
    }

    @Test
    fun theNameIsLimitedTo100Characters() = runTest {
        val viewModel = SearchViewModel(api)

        viewModel.onNameChanged("a".repeat(150))

        assertEquals(100, viewModel.uiState.value.draft.name.length)
    }

    @Test
    fun aNewSearchWinsOverAFirstPageInProgress() = runTest {
        val viewModel = openedViewModel()
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()

        api.searchResponses += success(version = 1, page = 0, totalPages = 1, ids = 100L..101L)
        api.searchGate = first
        viewModel.onNameChanged("ana")
        viewModel.onSearch()
        runCurrent()

        api.searchResponses += success(version = 1, page = 0, totalPages = 1, ids = 200L..201L)
        api.searchGate = second
        viewModel.onNameChanged("beto")
        viewModel.onSearch()
        runCurrent()

        second.complete(Unit) // la última llega primero
        first.complete(Unit) // y la vieja después: tiene que descartarse (7a)
        advanceUntilIdle()

        assertEquals(listOf(200L, 201L), viewModel.ids())
        assertEquals("beto", viewModel.uiState.value.applied?.name)
        assertNull(viewModel.uiState.value.loading)
    }

    @Test
    fun aNewSearchWinsOverALoadMoreInProgress() = runTest {
        api.searchResponses += success(version = 1, page = 0, totalPages = 2, ids = 1L..20L)
        val viewModel = openedViewModel()

        val loadMore = CompletableDeferred<Unit>()
        api.searchResponses += success(version = 1, page = 1, totalPages = 2, ids = 21L..25L)
        api.searchGate = loadMore
        viewModel.onLoadMore()
        runCurrent()

        api.searchResponses += success(version = 1, page = 0, totalPages = 1, ids = 300L..302L)
        viewModel.onNameChanged("ana")
        viewModel.onSearch() // "Buscar" está habilitado durante la carga
        advanceUntilIdle()
        loadMore.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(300L, 301L, 302L), viewModel.ids(), "la página 1 de la búsqueda vieja no se mezcla")
        assertEquals(0, viewModel.uiState.value.page)
    }

    @Test
    fun aPageFromAnotherCatalogVersionRestartsTheSearchWithTheAppliedFilters() = runTest {
        api.searchResponses += success(version = 5, page = 0, totalPages = 2, ids = 1L..20L)
        api.searchResponses += success(version = 6, page = 1, totalPages = 2, ids = 21L..40L)
        api.searchResponses += success(version = 6, page = 0, totalPages = 2, ids = 101L..120L)
        val viewModel = SearchViewModel(api)
        viewModel.onNameChanged("ana")
        viewModel.onOpened()
        advanceUntilIdle()

        viewModel.onNameChanged("editado sin buscar")
        viewModel.onLoadMore()
        advanceUntilIdle()

        val query = ProfessionalQuery(name = "ana")
        assertEquals(listOf(query to 0, query to 1, query to 0), api.searchRequests, "reinicia la página 0 con applied")
        val state = viewModel.uiState.value
        assertEquals((101L..120L).toList(), viewModel.ids())
        assertTrue(viewModel.ids().none { it in 21L..40L }, "la página 1 descartada no llega a la lista")
        assertEquals(6L, state.catalogVersion)
        assertEquals(0, state.page)
        assertTrue(state.catalogUpdated)
        assertTrue(state.canLoadMore)

        viewModel.onSearch() // el aviso dura hasta la próxima búsqueda
        assertFalse(viewModel.uiState.value.catalogUpdated)
    }

    @Test
    fun noResultsIsAnEmptyResult() = runTest {
        api.defaultSearchResult = success(version = 1, page = 0, totalPages = 0, ids = LongRange.EMPTY)
        val viewModel = openedViewModel()

        assertTrue(viewModel.uiState.value.isEmptyResult)
        assertFalse(viewModel.uiState.value.canLoadMore)
        assertNull(viewModel.uiState.value.searchError)
    }

    @Test
    fun a401HasNoOwnMessageButIsStillAFailure() = runTest {
        val unauthorized = ApiResult.Failure(ApiError.Http(Service.CATALOGO, 401, body = null, retryAfterSeconds = null))
        api.categoriesResult = unauthorized
        api.defaultSearchResult = unauthorized
        val viewModel = openedViewModel()

        val state = viewModel.uiState.value
        assertNull(state.searchError)
        assertNull(state.categoriesError)
        assertEquals(0, state.failedPage)
        assertFalse(state.isEmptyResult, "no es \"No hay profesionales\": App ya vuelve al login")
        assertFalse(state.canLoadMore)
    }

    @Test
    fun a401OnALaterPageDoesNotOfferLoadMore() = runTest {
        api.searchResponses += success(version = 1, page = 0, totalPages = 3, ids = 1L..20L)
        api.searchResponses += ApiResult.Failure(ApiError.Http(Service.CATALOGO, 401, body = null, retryAfterSeconds = null))
        val viewModel = openedViewModel()

        viewModel.onLoadMore()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.searchError)
        assertFalse(viewModel.uiState.value.canLoadMore)
    }

    @Test
    fun retryRepeatsTheFailedFirstPage() = runTest {
        api.searchResponses += ApiResult.Failure(ApiError.NoResponse(Service.CATALOGO))
        val viewModel = openedViewModel()
        assertEquals("El servicio de catálogo no respondió", viewModel.uiState.value.searchError)
        assertFalse(viewModel.uiState.value.isEmptyResult)

        viewModel.onRetrySearch()
        assertNull(viewModel.uiState.value.failedPage, "se limpia al empezar")
        assertNull(viewModel.uiState.value.searchError)
        advanceUntilIdle()

        assertEquals(listOf(ProfessionalQuery() to 0, ProfessionalQuery() to 0), api.searchRequests)
        assertEquals(listOf(1L, 2L, 3L), viewModel.ids())
    }

    @Test
    fun retryRepeatsTheFailedLaterPageAndKeepsTheList() = runTest {
        api.searchResponses += success(version = 1, page = 0, totalPages = 2, ids = 1L..20L)
        api.searchResponses += ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO))
        api.searchResponses += success(version = 1, page = 1, totalPages = 2, ids = 21L..22L)
        val viewModel = openedViewModel()

        viewModel.onLoadMore()
        advanceUntilIdle()
        assertEquals(20, viewModel.ids().size, "la lista queda")
        assertEquals(1, viewModel.uiState.value.failedPage)
        assertFalse(viewModel.uiState.value.canLoadMore, "el error tiene su Reintentar")

        viewModel.onRetrySearch()
        advanceUntilIdle()

        assertEquals(listOf(0, 1, 1), api.searchRequests.map { it.second })
        assertEquals((1L..22L).toList(), viewModel.ids())
        assertNull(viewModel.uiState.value.failedPage)
    }

    // --- Paso 8: abrir la disponibilidad ---

    @Test
    fun anEnabledProfessionalOpensItsAvailabilityOnceAndADisabledOneOpensNothing() = runTest {
        val viewModel = openedViewModel()

        viewModel.onProfessionalSelected(professional(id = 9, enabled = false))
        assertNull(viewModel.uiState.value.openAvailability)

        viewModel.onProfessionalSelected(professional(id = 7, enabled = true))
        assertEquals(7L, viewModel.uiState.value.openAvailability)

        // La pestaña navegó: el evento no se repite al volver.
        viewModel.onAvailabilityOpened()
        assertNull(viewModel.uiState.value.openAvailability)
    }
}
