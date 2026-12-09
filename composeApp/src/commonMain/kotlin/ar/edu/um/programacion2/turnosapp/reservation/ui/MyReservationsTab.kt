package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.main.LocalMainTabViewModels
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabOptions

/**
 * Pestaña Mis reservas (CU-09): el selector de grupos, la lista con "Cargar más" y el aviso de la cátedra. Solo dibuja
 * el estado y llama al ViewModel. Tocar un proceso abre su pantalla (CU-07).
 */
object MyReservationsTab : Tab {
    override val options: TabOptions
        @Composable
        get() {
            val icon = rememberVectorPainter(Icons.Default.Event)
            return remember { TabOptions(index = 1u, title = "Mis reservas", icon = icon) }
        }

    @Composable
    override fun Content() {
        // Lo crea MainScreen, así sobrevive a que se apile un proceso encima (DPA-15).
        val viewModel = LocalMainTabViewModels.current.reservations
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        // Paso 7: recarga cada vez que la pestaña vuelve a verse. LifecycleStartEffect corre al entrar en la
        // composición (al elegirla, al volver de una pantalla apilada, al rotar) y también al volver del segundo plano,
        // que LaunchedEffect(Unit) no ve (medido en el issue #11). Al dejar de verse no se cancela nada.
        LifecycleStartEffect(Unit) {
            viewModel.onVisible()
            onStopOrDispose { }
        }

        // Paso 6. El proceso se apila en el Navigator raíz (el parent del de la pestaña), encima de MainScreen: tapa la
        // barra y "atrás" vuelve acá.
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(state.openProcess) {
            val processId = state.openProcess ?: return@LaunchedEffect
            val root = requireNotNull(navigator.parent) { "La pestaña tiene que estar dentro del Navigator raíz" }
            root.push(ReservationProcessScreen(processId))
            viewModel.onProcessOpened()
        }

        MyReservationsContent(state = state, viewModel = viewModel)
    }
}

@Composable
private fun MyReservationsContent(state: MyReservationsUiState, viewModel: MyReservationsViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { FilterSelector(state.filter, onSelected = viewModel::onFilterSelected) }

        // Una recarga con la lista a la vista: la lista sigue y arriba se ve que está cargando.
        if (state.loading == ReservationsLoading.FIRST_PAGE && state.processes.isNotEmpty()) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (state.showCatedraNotice) {
            item {
                Text(
                    CATEDRA_NOT_UP_TO_DATE_TEXT,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        if (state.isEmptyResult) {
            item {
                Text(
                    emptyListText(state.filter),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Con key: los id no se repiten, porque appendPage descarta los repetidos (DPA-14).
        items(state.processes, key = { it.id }) { process ->
            ReservationRow(process, onClick = { viewModel.onProcessSelected(process.id) })
        }

        val loadingBelow = state.loading == ReservationsLoading.NEXT_PAGE ||
            (state.loading == ReservationsLoading.FIRST_PAGE && state.processes.isEmpty())
        if (loadingBelow) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        state.errorMessage?.let { message ->
            item { ErrorNotice(message = message, onRetry = viewModel::onRetry) }
        }
        if (state.canLoadMore) {
            item {
                OutlinedButton(onClick = viewModel::onLoadMore, modifier = Modifier.fillMaxWidth()) {
                    Text("Cargar más")
                }
            }
        }
    }
}

/** Paso 1: un chip por grupo, con "Todas" por defecto. Se desplaza de costado si no entra. */
@Composable
private fun FilterSelector(selected: ReservationFilter, onSelected: (ReservationFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ReservationFilter.entries.forEach { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelected(filter) },
                label = { Text(filter.label) },
            )
        }
    }
}

/** Paso 4: el profesional y su categoría (los datos guardados al reservar), el turno y el estado en palabras. */
@Composable
private fun ReservationRow(process: ReservationProcess, onClick: () -> Unit) {
    val inProgress = isInProgress(process.status)
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "${process.professional.firstName} ${process.professional.lastName}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(process.professional.categoryName, style = MaterialTheme.typography.bodyMedium)
            Text(appointmentText(process), style = MaterialTheme.typography.bodyMedium)
            // La marca de "en curso": falta algo, y tocarla lleva al proceso (CU-07).
            if (inProgress) {
                Text("En curso", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                reservationStatusLabel(process.status),
                style = MaterialTheme.typography.titleSmall,
                color = if (inProgress) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
