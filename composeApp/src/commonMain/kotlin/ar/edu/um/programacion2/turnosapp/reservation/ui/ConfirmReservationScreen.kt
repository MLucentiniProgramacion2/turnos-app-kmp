package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.core.time.formatDayLabelWithYear
import ar.edu.um.programacion2.turnosapp.core.time.formatTime
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.core.ui.LoadingButton
import ar.edu.um.programacion2.turnosapp.main.MainScreen
import ar.edu.um.programacion2.turnosapp.main.MainTab
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

/**
 * El resumen del turno elegido y "Reservar" (CU-06). Se apila encima de la disponibilidad; al iniciarse la reserva,
 * el proceso lo **reemplaza**, así "atrás" desde el proceso vuelve a la disponibilidad (paso 5).
 */
class ConfirmReservationScreen(private val slot: ChosenSlot) : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos resúmenes compartirían el
    // estado (medido en el issue #5). Con una key única, cada uno tiene el suyo.
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val container = LocalAppContainer.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = viewModel { ConfirmReservationViewModel(slot, container.reservationApi) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        LaunchedEffect(state.openProcess) {
            val processId = state.openProcess ?: return@LaunchedEffect
            navigator.replace(ReservationProcessScreen(processId))
            viewModel.onProcessOpened()
        }

        // Ir a una pestaña: el pedido primero, así MainScreen lo encuentra al volver a verse.
        fun backToMain(tab: MainTab) {
            container.mainTabRequests.request(tab)
            navigator.popUntil { it is MainScreen }
        }

        ConfirmReservationContent(
            state = state,
            onReserve = viewModel::onReserve,
            onBack = { navigator.pop() },
            onAction = { action ->
                when (action) {
                    ConfirmAction.Retry -> viewModel.onReserve()
                    ConfirmAction.ChooseAnother, ConfirmAction.Back -> navigator.pop()
                    ConfirmAction.BackToSearch -> backToMain(MainTab.SEARCH)
                    ConfirmAction.MyReservations -> backToMain(MainTab.RESERVATIONS)
                    is ConfirmAction.ViewProcess -> navigator.replace(ReservationProcessScreen(action.processId))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmReservationContent(
    state: ConfirmReservationUiState,
    onReserve: () -> Unit,
    onBack: () -> Unit,
    onAction: (ConfirmAction) -> Unit,
) {
    // Con un pedido en curso no se sale desde la pantalla: viewModelScope lo cancelaría sin saber si llegó a turnos.
    val canLeave = !state.isSubmitting
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Confirmar reserva") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = canLeave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SlotSummary(state.slot)
            Text(
                "El paciente es el titular de la cuenta",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val failure = state.failure
            // Sin mensaje (el 401) no se muestra nada: App vuelve al login.
            if (failure?.message != null) {
                ErrorNotice(message = failure.message, onRetry = null)
                failure.actions.forEach { action ->
                    OutlinedButton(onClick = { onAction(action) }, modifier = Modifier.fillMaxWidth()) {
                        Text(confirmActionLabel(action))
                    }
                }
            } else {
                LoadingButton(text = "Reservar", loading = state.isSubmitting, onClick = onReserve, enabled = state.canReserve)
                OutlinedButton(onClick = onBack, enabled = canLeave, modifier = Modifier.fillMaxWidth()) {
                    Text("Volver")
                }
            }
        }
    }
}

@Composable
private fun SlotSummary(slot: ChosenSlot) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(slot.professionalName, style = MaterialTheme.typography.titleLarge)
            Text(slot.categoryName, style = MaterialTheme.typography.bodyMedium)
            Text(formatDayLabelWithYear(slot.date), style = MaterialTheme.typography.titleMedium)
            Text("De ${formatTime(slot.startTime)} a ${formatTime(slot.endTime)}", style = MaterialTheme.typography.titleMedium)
        }
    }
}
