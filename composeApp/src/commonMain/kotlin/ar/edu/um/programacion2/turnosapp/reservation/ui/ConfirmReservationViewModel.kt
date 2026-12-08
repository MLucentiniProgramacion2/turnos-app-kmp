package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lo que dibuja el resumen de la reserva (CU-06). */
data class ConfirmReservationUiState(
    val slot: ChosenSlot,
    val isSubmitting: Boolean = false,
    val failure: ConfirmFailure? = null,
    /** Evento de una sola vez: abrir el proceso con este `id` (paso 5, 4a y 4b). La pantalla lo consume. */
    val openProcess: String? = null,
) {
    /** "Reservar" se puede tocar si no hay un pedido en curso ni un proceso por abrir (paso 2). */
    val canReserve: Boolean get() = !isSubmitting && openProcess == null
}

/**
 * Reservar un turno (CU-06). No navega: deja el `id` del proceso como evento, y las acciones de un error las resuelve
 * la pantalla (volver, elegir otro, ir a Mis reservas). Nada se reintenta solo (DPA-06).
 */
class ConfirmReservationViewModel(
    slot: ChosenSlot,
    private val reservationApi: ReservationApiService,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConfirmReservationUiState(slot))
    val uiState: StateFlow<ConfirmReservationUiState> = _uiState.asStateFlow()

    /** "Reservar" y "Reintentar": el mismo pedido, que es seguro repetir (DPT-17). Un doble toque no manda dos. */
    fun onReserve() {
        val state = _uiState.value
        if (!state.canReserve) return
        _uiState.update { it.copy(isSubmitting = true, failure = null) }
        viewModelScope.launch {
            val slot = state.slot
            when (val result = reservationApi.startReservation(slot.professionalId, slot.date, slot.startTime)) {
                // 202 y 200 llevan a lo mismo: el proceso, nuevo o el que ya había para ese turno.
                is ApiResult.Success -> _uiState.update { it.copy(isSubmitting = false, openProcess = result.value.id) }
                is ApiResult.Failure -> _uiState.update {
                    it.copy(isSubmitting = false, failure = confirmReservationFailure(result.error))
                }
            }
        }
    }

    /** La pantalla ya abrió el proceso. */
    fun onProcessOpened() {
        _uiState.update { it.copy(openProcess = null) }
    }
}
