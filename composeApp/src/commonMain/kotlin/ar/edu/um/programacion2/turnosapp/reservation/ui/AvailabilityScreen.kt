@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.catalog.ui.categoryLabel
import ar.edu.um.programacion2.turnosapp.core.time.formatDayLabel
import ar.edu.um.programacion2.turnosapp.core.time.formatTime
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.reservation.network.model.AvailabilityDay
import ar.edu.um.programacion2.turnosapp.reservation.network.model.Slot
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlin.time.ExperimentalTime

/**
 * Los turnos libres de un profesional, por semana (CU-05). Se apila en el `Navigator` raíz, encima de `MainScreen`.
 * Solo lleva el id del profesional: Voyager guarda la pantalla para restaurarla, y con el id alcanza para recargarla.
 */
class AvailabilityScreen(private val professionalId: Long) : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos AvailabilityScreen
    // compartirían el estado (medido en el issue #5). Con una key única, cada una tiene el suyo.
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val container = LocalAppContainer.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = viewModel { AvailabilityViewModel(professionalId, container.reservationApi, container.clock) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        // Una vez por aparición: al abrirse, al volver del resumen y al recrearse la actividad. El ViewModel decide si
        // carga, recarga o no pide nada (CU-05, paso 6).
        LaunchedEffect(Unit) { viewModel.onShown() }

        LaunchedEffect(state.openConfirmation) {
            val chosen = state.openConfirmation ?: return@LaunchedEffect
            navigator.push(ConfirmReservationScreen(chosen))
            viewModel.onConfirmationOpened()
        }

        AvailabilityContent(state = state, viewModel = viewModel, onBack = { navigator.pop() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AvailabilityContent(state: AvailabilityUiState, viewModel: AvailabilityViewModel, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Turnos disponibles") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.professional?.let { professional ->
                item {
                    Column {
                        Text("${professional.firstName} ${professional.lastName}", style = MaterialTheme.typography.titleLarge)
                        Text(
                            categoryLabel(professional.category.name, professional.category.enabled),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item { WeekBar(state, viewModel) }

            // Recargando la misma semana: los días siguen a la vista, con una barra arriba.
            if (state.isLoading && state.days.isNotEmpty()) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            if (state.isLoading && state.days.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.failure?.let { failure ->
                // Sin mensaje (el 401) no se muestra nada: App vuelve al login.
                failure.message?.let { message ->
                    item {
                        when (failure.action) {
                            AvailabilityAction.RETRY -> ErrorNotice(message = message, onRetry = viewModel::onRetry)
                            AvailabilityAction.BACK -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErrorNotice(message = message, onRetry = null)
                                OutlinedButton(onClick = onBack) { Text("Volver") }
                            }
                        }
                    }
                }
            }
            if (state.noFreeSlotsThisWeek) {
                item {
                    Text(
                        "No hay turnos libres esta semana",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            items(state.days, key = { it.date.toString() }) { day ->
                DayCard(day, onSlotSelected = { slot -> viewModel.onSlotSelected(day.date, slot) })
            }
        }
    }
}

/** "Anterior", la semana y "Siguiente". Habilitados aunque haya una carga en curso: la nueva semana la reemplaza. */
@Composable
private fun WeekBar(state: AvailabilityUiState, viewModel: AvailabilityViewModel) {
    val week = state.week ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Del ${formatDayLabel(week.from)} al ${formatDayLabel(week.to)}",
            style = MaterialTheme.typography.titleMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = viewModel::onPreviousWeek, enabled = state.canGoPrevious, modifier = Modifier.weight(1f)) {
                Text("Anterior")
            }
            OutlinedButton(onClick = viewModel::onNextWeek, enabled = state.canGoNext, modifier = Modifier.weight(1f)) {
                Text("Siguiente")
            }
        }
    }
}

@Composable
private fun DayCard(day: AvailabilityDay, onSlotSelected: (Slot) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(formatDayLabel(day.date), style = MaterialTheme.typography.titleMedium)
            val text = dayStatusText(day.status)
            if (text != null) {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                SlotGrid(day.slots, onSlotSelected)
            }
        }
    }
}

/** Un botón por turno, de a tres por fila. El toque abre el resumen de la reserva (CU-06). */
@Composable
private fun SlotGrid(slots: List<Slot>, onSlotSelected: (Slot) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        slots.chunked(SLOTS_PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { slot ->
                    OutlinedButton(onClick = { onSlotSelected(slot) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) {
                        Text("${formatTime(slot.startTime)} – ${formatTime(slot.endTime)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                // Completa la última fila para que los botones tengan el mismo ancho.
                repeat(SLOTS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private const val SLOTS_PER_ROW = 3
