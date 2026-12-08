package ar.edu.um.programacion2.turnosapp.catalog.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.catalog.network.CatalogApiService
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Category
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Professional
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Weekday
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Qué página se está cargando: la primera de una búsqueda o la siguiente ("Cargar más"). */
enum class SearchLoading { FIRST_PAGE, NEXT_PAGE }

/**
 * Lo que dibuja la pestaña Buscar (CU-04). Hay dos juegos de filtros: [draft], los que el usuario está editando, y
 * [applied], los de la última búsqueda hecha, que es la que está a la vista. "Cargar más", "Reintentar" y el reinicio
 * por versión (7b) usan [applied]: tocar un filtro sin apretar "Buscar" no mezcla nada.
 */
data class SearchUiState(
    /** Ordenadas por nombre ([sortedByName]). Vacía si fallaron: el selector queda en "Todas" (1a). */
    val categories: List<Category> = emptyList(),
    val categoriesLoading: Boolean = false,
    /** La causa de que fallaran las categorías, con "Reintentar". `null` también en el 401. */
    val categoriesError: String? = null,
    val draft: SearchFilters = SearchFilters(),
    /** `null` mientras no se hizo ninguna búsqueda. */
    val applied: SearchFilters? = null,
    val professionals: List<Professional> = emptyList(),
    /** La última página cargada de [applied]; -1 si todavía ninguna. */
    val page: Int = -1,
    val totalPages: Int = 0,
    /** La versión del catálogo de la página 0 de [applied]: las siguientes tienen que traer la misma (7b). */
    val catalogVersion: Long? = null,
    val loading: SearchLoading? = null,
    /** El mensaje del error de la búsqueda. Puede ser `null` aunque haya fallado (el 401): ver [failedPage]. */
    val searchError: String? = null,
    /** La página que falló y que repite "Reintentar". Una falla es una falla, tenga mensaje o no. */
    val failedPage: Int? = null,
    /** Aviso "El catálogo se actualizó" después de un reinicio por versión (7b), hasta la próxima búsqueda. */
    val catalogUpdated: Boolean = false,
    /**
     * Evento de una sola vez (paso 8): abrir la disponibilidad de este profesional. La pestaña navega y avisa con
     * [SearchViewModel.onAvailabilityOpened].
     */
    val openAvailability: Long? = null,
) {
    /** CU-04, 5a: el error de la franja que se está editando, a la vista mientras exista. */
    val timeRangeError: String? get() = validateTimeRange(draft.day, draft.from, draft.to)

    /** "Buscar" se deshabilita con la franja inválida. Con una carga en curso sigue habilitado: gana la última (7a). */
    val canSearch: Boolean get() = timeRangeError == null

    /** "Cargar más" solo si quedan páginas (`page + 1 < totalPages`), sin una carga en curso ni una falla a la vista. */
    val canLoadMore: Boolean
        get() = applied != null && loading == null && failedPage == null && page + 1 < totalPages

    /** "No hay profesionales con esos filtros" (6a): la búsqueda terminó bien y no trajo nada. */
    val isEmptyResult: Boolean
        get() = applied != null && loading == null && failedPage == null && professionals.isEmpty()
}

/**
 * Buscar profesionales (CU-04). Vive mientras vive `MainScreen`: al cambiar de pestaña y volver, se conservan filtros y
 * lista; al cerrar sesión, `TabDisposable` lo libera.
 */
class SearchViewModel(
    private val catalogApi: CatalogApiService,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    /** Si ya se hizo la carga inicial. Al volver a la pestaña no se repite, tampoco si falló (DPA-06). */
    private var opened = false

    /**
     * La carga de páginas en curso (una búsqueda o un "Cargar más"). Una búsqueda nueva lo cancela: gana la última y la
     * respuesta vieja no llega a la lista (7a).
     */
    private var searchJob: Job? = null

    /** La pestaña apareció. Solo la primera vez: las categorías y la búsqueda sin filtros (pasos 1 y 2). */
    fun onOpened() {
        if (opened) return
        opened = true
        loadCategories()
        startSearch(_uiState.value.draft)
    }

    fun onCategorySelected(categoryId: Long?) = updateDraft { it.copy(categoryId = categoryId) }

    /** No acepta más de [NAME_MAX_LENGTH] caracteres ([limitName]). */
    fun onNameChanged(text: String) = updateDraft { it.copy(name = limitName(text)) }

    fun onStatusSelected(status: StatusFilter) = updateDraft { it.copy(status = status) }

    /** Sin día no hay franja: quitarlo limpia "desde" y "hasta". */
    fun onDaySelected(day: Weekday?) = updateDraft {
        if (day == null) it.copy(day = null, from = null, to = null) else it.copy(day = day)
    }

    fun onFromSelected(time: String?) = updateDraft { it.copy(from = time) }

    fun onToSelected(time: String?) = updateDraft { it.copy(to = time) }

    /** "Buscar": con la franja inválida no sale ningún pedido (5a); si no, reemplaza la lista (paso 6). */
    fun onSearch() {
        val state = _uiState.value
        if (!state.canSearch) return
        startSearch(state.draft)
    }

    /** "Cargar más": la página siguiente de [SearchUiState.applied], que se agrega a la lista (paso 7). */
    fun onLoadMore() {
        if (!_uiState.value.canLoadMore) return
        loadNextPage()
    }

    /** Repite la página que falló, con los filtros de la última búsqueda. */
    fun onRetrySearch() {
        val state = _uiState.value
        val failedPage = state.failedPage ?: return
        val applied = state.applied ?: return
        if (failedPage == 0) startSearch(applied, catalogUpdated = state.catalogUpdated) else loadNextPage()
    }

    /** Paso 8: un profesional habilitado abre su disponibilidad; uno deshabilitado no abre nada. */
    fun onProfessionalSelected(professional: Professional) {
        if (!professional.enabled) return
        _uiState.update { it.copy(openAvailability = professional.id) }
    }

    /** La pestaña ya abrió la disponibilidad: el evento no se repite (por ejemplo, al volver a la pestaña). */
    fun onAvailabilityOpened() {
        _uiState.update { it.copy(openAvailability = null) }
    }

    fun onRetryCategories() {
        if (_uiState.value.categoriesLoading) return
        loadCategories()
    }

    private fun updateDraft(change: (SearchFilters) -> SearchFilters) {
        _uiState.update { it.copy(draft = change(it.draft)) }
    }

    private fun loadCategories() {
        _uiState.update { it.copy(categoriesLoading = true, categoriesError = null) }
        viewModelScope.launch {
            when (val result = catalogApi.categories()) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(categories = sortedByName(result.value.categories), categoriesLoading = false)
                }
                is ApiResult.Failure -> _uiState.update {
                    it.copy(categoriesLoading = false, categoriesError = categoriesErrorMessage(result.error))
                }
            }
        }
    }

    /** Una búsqueda desde la página 0 con [filters]: vacía la lista, así lo que está a la vista es siempre de [filters]. */
    private fun startSearch(filters: SearchFilters, catalogUpdated: Boolean = false) {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                applied = filters,
                professionals = emptyList(),
                page = -1,
                totalPages = 0,
                catalogVersion = null,
                loading = SearchLoading.FIRST_PAGE,
                searchError = null,
                failedPage = null,
                catalogUpdated = catalogUpdated,
            )
        }
        searchJob = viewModelScope.launch { loadPage(filters, page = 0) }
    }

    /** La página siguiente a la última cargada ("Cargar más", o "Reintentar" de una página mayor que 0). */
    private fun loadNextPage() {
        val state = _uiState.value
        val filters = state.applied ?: return
        val page = state.page + 1
        _uiState.update { it.copy(loading = SearchLoading.NEXT_PAGE, searchError = null, failedPage = null) }
        searchJob = viewModelScope.launch { loadPage(filters, page) }
    }

    private suspend fun loadPage(filters: SearchFilters, page: Int) {
        when (val result = catalogApi.searchProfessionals(filters.toQuery(), page)) {
            is ApiResult.Success -> {
                val received = result.value
                if (page > 0 && received.catalogVersion != _uiState.value.catalogVersion) {
                    // 7b: la página es de otra versión del catálogo y podría repetir o saltear profesionales. Se
                    // descarta y se reinicia desde la página 0 con los mismos filtros. startSearch cancela searchJob,
                    // que es esta misma corrutina: no pasa nada, porque después viene el return, y la búsqueda nueva
                    // es otra corrutina de viewModelScope (hermana, no hija de esta), así que esa cancelación no la
                    // alcanza. No hay bucle: la página 0 nueva fija la versión nueva.
                    startSearch(filters, catalogUpdated = true)
                    return
                }
                _uiState.update {
                    it.copy(
                        professionals = if (page == 0) received.professionals else it.professionals + received.professionals,
                        page = page,
                        totalPages = received.totalPages,
                        catalogVersion = if (page == 0) received.catalogVersion else it.catalogVersion,
                        loading = null,
                    )
                }
            }
            is ApiResult.Failure -> _uiState.update {
                it.copy(loading = null, searchError = searchErrorMessage(result.error), failedPage = page)
            }
        }
    }
}
