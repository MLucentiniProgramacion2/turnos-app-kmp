package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Qué página se está cargando: la primera (una carga o una recarga) o la siguiente ("Cargar más"). */
enum class ReservationsLoading { FIRST_PAGE, NEXT_PAGE }

/** Lo que dibuja la pestaña Mis reservas (CU-09). */
data class MyReservationsUiState(
    val filter: ReservationFilter = ReservationFilter.ALL,
    /** Los procesos a la vista, en el orden del backend y sin `id` repetidos (DPA-14). */
    val processes: List<ReservationProcess> = emptyList(),
    /** La última página cargada; -1 si todavía ninguna. */
    val page: Int = -1,
    val totalPages: Int = 0,
    /** Ya llegó la página 0 de [filter]. Mientras se recarga, la lista anterior sigue a la vista. */
    val loaded: Boolean = false,
    /** `false` si alguna página a la vista vino con `catedraUpToDate: false` (3a). */
    val catedraUpToDate: Boolean = true,
    val loading: ReservationsLoading? = null,
    /** El mensaje del error. Puede ser `null` aunque haya fallado (el 401): ver [failedPage]. */
    val errorMessage: String? = null,
    /** La página que falló y que repite "Reintentar". */
    val failedPage: Int? = null,
    /** Evento de una sola vez (paso 6): abrir este proceso (CU-07). La pestaña navega y avisa con `onProcessOpened`. */
    val openProcess: String? = null,
) {
    /** "Cargar más" solo si quedan páginas (`page + 1 < totalPages`), sin una carga en curso ni una falla. */
    val canLoadMore: Boolean get() = loaded && loading == null && failedPage == null && page + 1 < totalPages

    /** 3b: la carga terminó bien y no trajo nada. */
    val isEmptyResult: Boolean get() = loaded && loading == null && failedPage == null && processes.isEmpty()

    /** 3a: el aviso de la cátedra, arriba de la lista. No es un error. */
    val showCatedraNotice: Boolean get() = loaded && !catedraUpToDate
}

/**
 * Consultar mis reservas (CU-09). Lo crea `MainScreen` (DPA-15): sobrevive a cambiar de pestaña y a que se apile un
 * proceso encima. Recarga desde la página 0 cada vez que la pestaña vuelve a verse ([onVisible]) y cuando el usuario lo
 * pide desde otra pantalla ([onReloadRequested], "Ir a Mis reservas" o "Ver mis reservas"). Nada se reintenta solo
 * (DPA-06).
 */
class MyReservationsViewModel(
    private val reservationApi: ReservationApiService,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MyReservationsUiState())
    val uiState: StateFlow<MyReservationsUiState> = _uiState.asStateFlow()

    /**
     * La carga en curso (una página 0 o un "Cargar más"). Cambiar el filtro o un pedido explícito la cancela: la
     * respuesta vieja nunca llega a la lista, porque una corrutina cancelada no sigue después de la llamada a la red.
     */
    private var loadJob: Job? = null

    /**
     * La pestaña volvió a verse (paso 7): al elegirla, al volver de una pantalla apilada, al volver del segundo plano o
     * al rotar. Recarga desde la página 0 con el filtro elegido, salvo en dos casos:
     * - con un error a la vista: recargar sería un reintento automático (DPA-06); el usuario decide con "Reintentar";
     * - con una carga en curso: se la deja terminar.
     */
    fun onVisible() {
        val state = _uiState.value
        if (state.loading != null || state.failedPage != null) return
        startFirstPage(state.filter, keepList = true)
    }

    /**
     * "Ir a Mis reservas" o "Ver mis reservas" desde otra pantalla (paso 7): es un pedido del usuario, así que recarga
     * aunque haya un error a la vista. Si ya hay una página 0 en curso (por ejemplo, la que acaba de lanzar [onVisible]
     * al volver a verse), no pide otra: es la misma página con el mismo filtro. Un "Cargar más" en curso se cancela.
     */
    fun onReloadRequested() {
        val state = _uiState.value
        if (state.loading == ReservationsLoading.FIRST_PAGE) return
        startFirstPage(state.filter, keepList = state.failedPage == null)
    }

    /** Otro grupo (paso 1): vacía la lista, así lo que está a la vista es siempre del filtro elegido. */
    fun onFilterSelected(filter: ReservationFilter) {
        if (filter == _uiState.value.filter) return
        startFirstPage(filter, keepList = false)
    }

    /** "Cargar más" (paso 5): la página siguiente, que se agrega sin repetidos. */
    fun onLoadMore() {
        if (!_uiState.value.canLoadMore) return
        loadNextPage()
    }

    /** "Reintentar": repite la página que falló, con el filtro elegido. */
    fun onRetry() {
        val state = _uiState.value
        val failedPage = state.failedPage ?: return
        if (failedPage == 0) startFirstPage(state.filter, keepList = false) else loadNextPage()
    }

    /** Paso 6: abre el proceso (CU-07). Si está confirmado, desde ahí se cancela (CU-10). */
    fun onProcessSelected(processId: String) {
        _uiState.update { it.copy(openProcess = processId) }
    }

    /** La pestaña ya abrió el proceso: el evento no se repite (por ejemplo, al volver a la pestaña). */
    fun onProcessOpened() {
        _uiState.update { it.copy(openProcess = null) }
    }

    /**
     * Una carga desde la página 0 con [filter]. Con [keepList], la lista anterior sigue a la vista hasta que llega la
     * nueva (una recarga del mismo filtro, sin parpadeo); si no, se vacía (otro filtro, o reintentar la página 0).
     */
    private fun startFirstPage(filter: ReservationFilter, keepList: Boolean) {
        loadJob?.cancel()
        _uiState.update {
            if (keepList) {
                it.copy(
                    filter = filter,
                    loading = ReservationsLoading.FIRST_PAGE,
                    errorMessage = null,
                    failedPage = null,
                )
            } else {
                it.copy(
                    filter = filter,
                    processes = emptyList(),
                    page = -1,
                    totalPages = 0,
                    loaded = false,
                    catedraUpToDate = true,
                    loading = ReservationsLoading.FIRST_PAGE,
                    errorMessage = null,
                    failedPage = null,
                )
            }
        }
        loadJob = viewModelScope.launch { loadPage(filter, page = 0) }
    }

    /** La página siguiente a la última cargada ("Cargar más", o "Reintentar" de una página mayor que 0). */
    private fun loadNextPage() {
        val state = _uiState.value
        val page = state.page + 1
        _uiState.update { it.copy(loading = ReservationsLoading.NEXT_PAGE, errorMessage = null, failedPage = null) }
        loadJob = viewModelScope.launch { loadPage(state.filter, page) }
    }

    private suspend fun loadPage(filter: ReservationFilter, page: Int) {
        when (val result = reservationApi.myReservations(filter.statuses, page)) {
            is ApiResult.Success -> {
                val received = result.value
                _uiState.update {
                    it.copy(
                        processes = appendPage(if (page == 0) emptyList() else it.processes, received.processes),
                        page = page,
                        totalPages = received.totalPages,
                        loaded = true,
                        // La página 0 lo fija; cada página siguiente lo puede apagar, nunca prender.
                        catedraUpToDate = if (page == 0) {
                            received.catedraUpToDate
                        } else {
                            it.catedraUpToDate && received.catedraUpToDate
                        },
                        loading = null,
                    )
                }
            }
            is ApiResult.Failure -> _uiState.update {
                val message = myReservationsErrorMessage(result.error)
                if (page == 0) {
                    // La lista anterior ya no es de confianza: queda el error con "Reintentar".
                    it.copy(
                        processes = emptyList(),
                        page = -1,
                        totalPages = 0,
                        loaded = false,
                        catedraUpToDate = true,
                        loading = null,
                        errorMessage = message,
                        failedPage = 0,
                    )
                } else {
                    it.copy(loading = null, errorMessage = message, failedPage = page)
                }
            }
        }
    }
}
