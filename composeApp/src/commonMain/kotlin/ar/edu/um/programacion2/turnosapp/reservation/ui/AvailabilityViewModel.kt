@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.time.todayInAttentionZone
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityDay
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityProfessional
import ar.edu.um.programacion2.turnosapp.reservation.network.model.DayStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Slot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Lo que dibuja la disponibilidad de un profesional (CU-05). */
data class AvailabilityUiState(
    /** La semana a la vista, o la que se está pidiendo. `null` antes de la primera carga. */
    val week: Week? = null,
    /** El profesional de la última respuesta. Se conserva al cambiar de semana y ante un error. */
    val professional: AvailabilityProfessional? = null,
    /** Los días de [week]. Al recargar la misma semana se conservan hasta que llega la respuesta. */
    val days: List<AvailabilityDay> = emptyList(),
    val isLoading: Boolean = false,
    /** El error de la última carga, con su acción. Una falla es una falla aunque no tenga mensaje (el 401). */
    val failure: AvailabilityFailure? = null,
    /** Evento de una sola vez: abrir el resumen de este turno (CU-06). La pantalla lo consume. */
    val openConfirmation: ChosenSlot? = null,
) {
    val canGoPrevious: Boolean get() = week?.hasPrevious == true
    val canGoNext: Boolean get() = week?.hasNext == true

    /** "No hay turnos libres esta semana" (CU-05, paso 5): la semana cargó y ningún día es `AVAILABLE`. */
    val noFreeSlotsThisWeek: Boolean
        get() = failure == null && days.isNotEmpty() && days.none { it.status == DayStatus.AVAILABLE }
}

/**
 * Consultar turnos disponibles (CU-05). Recibe el [clock] por constructor para calcular "hoy" en la zona de atención:
 * en la app es el del sistema; en los tests, uno falso.
 */
class AvailabilityViewModel(
    private val professionalId: Long,
    private val reservationApi: ReservationApiService,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AvailabilityUiState())
    val uiState: StateFlow<AvailabilityUiState> = _uiState.asStateFlow()

    /** Si la pantalla ya apareció alguna vez (la primera aparición carga la semana 0). */
    private var shown = false

    /** El pedido en curso. Cambiar de semana lo cancela: gana la última semana pedida, como en la búsqueda (7a). */
    private var loadJob: Job? = null

    /**
     * La pantalla apareció (la primera vez, al volver del resumen o al recrearse la actividad). La primera vez carga la
     * semana 0. Después, recarga la semana a la vista: la disponibilidad es una foto del momento (CU-05, paso 6). Salvo
     * en dos casos, en los que no pide nada:
     * - con un error a la vista: recargar sería un reintento automático (DPA-06); el usuario decide con "Reintentar";
     * - con un pedido en curso (por ejemplo, al rotar durante la carga): se lo deja terminar.
     */
    fun onShown() {
        if (!shown) {
            shown = true
            load(index = 0, keepDays = false)
            return
        }
        val state = _uiState.value
        if (state.isLoading || state.failure != null) return
        load(index = state.week?.index ?: 0, keepDays = true)
    }

    fun onPreviousWeek() {
        val week = _uiState.value.week ?: return
        if (!week.hasPrevious) return
        load(index = week.index - 1, keepDays = false)
    }

    fun onNextWeek() {
        val week = _uiState.value.week ?: return
        if (!week.hasNext) return
        load(index = week.index + 1, keepDays = false)
    }

    /** El usuario tocó un turno libre: abre su resumen (CU-06), con el profesional de la última respuesta. */
    fun onSlotSelected(date: LocalDate, slot: Slot) {
        val professional = _uiState.value.professional ?: return
        val chosen = ChosenSlot(
            professionalId = professional.id,
            professionalName = "${professional.firstName} ${professional.lastName}",
            categoryName = professional.category.name,
            date = date,
            startTime = slot.startTime,
            endTime = slot.endTime,
        )
        _uiState.update { it.copy(openConfirmation = chosen) }
    }

    /** La pantalla ya abrió el resumen. */
    fun onConfirmationOpened() {
        _uiState.update { it.copy(openConfirmation = null) }
    }

    /** "Reintentar": repite la semana que falló. */
    fun onRetry() {
        val state = _uiState.value
        if (state.failure == null) return
        load(index = state.week?.index ?: 0, keepDays = false)
    }

    /**
     * Pide la semana [index]. Las fechas salen del "hoy" de este momento, no del de la carga anterior: pasada la
     * medianoche, la misma semana corre un día y nunca se pide un `from` pasado (DPA-09).
     */
    private fun load(index: Int, keepDays: Boolean) {
        val week = weekOf(todayInAttentionZone(clock), index) ?: return
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                week = week,
                days = if (keepDays) it.days else emptyList(),
                isLoading = true,
                failure = null,
            )
        }
        loadJob = viewModelScope.launch {
            when (val result = reservationApi.availability(professionalId, week.from, week.to)) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(professional = result.value.professional, days = result.value.days, isLoading = false)
                }
                is ApiResult.Failure -> _uiState.update {
                    it.copy(days = emptyList(), isLoading = false, failure = availabilityFailure(result.error))
                }
            }
        }
    }
}
