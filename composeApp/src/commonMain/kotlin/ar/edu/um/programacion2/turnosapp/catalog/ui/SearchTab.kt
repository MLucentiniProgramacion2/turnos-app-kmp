package ar.edu.um.programacion2.turnosapp.catalog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Professional
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Weekday
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.main.LocalMainTabViewModels
import ar.edu.um.programacion2.turnosapp.reservation.ui.AvailabilityScreen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabOptions

/**
 * Pestaña Buscar (CU-04): los filtros arriba y la lista con "Cargar más". Solo dibuja el estado y llama al ViewModel.
 * Tocar un profesional habilitado abre su disponibilidad (paso 8, CU-05).
 */
object SearchTab : Tab {
    override val options: TabOptions
        @Composable
        get() {
            val icon = rememberVectorPainter(Icons.Default.Search)
            return remember { TabOptions(index = 0u, title = "Buscar", icon = icon) }
        }

    @Composable
    override fun Content() {
        // Lo crea MainScreen, así sobrevive a que se apile la disponibilidad encima (DPA-15).
        val viewModel = LocalMainTabViewModels.current.search
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        // Una vez por aparición; el ViewModel decide que solo la primera carga (al volver, se conserva todo).
        LaunchedEffect(Unit) { viewModel.onOpened() }

        // Paso 8. Dentro de una pestaña, LocalNavigator es el Navigator interno del TabNavigator; la disponibilidad se
        // apila en el raíz (su parent), encima de MainScreen, así tapa la barra de pestañas y "atrás" vuelve acá.
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(state.openAvailability) {
            val professionalId = state.openAvailability ?: return@LaunchedEffect
            val root = requireNotNull(navigator.parent) { "La pestaña tiene que estar dentro del Navigator raíz" }
            root.push(AvailabilityScreen(professionalId))
            viewModel.onAvailabilityOpened()
        }

        SearchContent(state = state, viewModel = viewModel)
    }
}

@Composable
private fun SearchContent(state: SearchUiState, viewModel: SearchViewModel) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Filters(state, viewModel) }

        if (state.catalogUpdated) {
            item {
                Text(
                    "El catálogo se actualizó",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (state.isEmptyResult) {
            item {
                Text(
                    "No hay profesionales con esos filtros",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Sin `key`: la lista viene de una sola versión del catálogo y ordenada por id, pero una key repetida haría
        // fallar a LazyColumn, y la posición alcanza para una lista que solo crece al final.
        items(state.professionals) { ProfessionalRow(it, onClick = { viewModel.onProfessionalSelected(it) }) }

        // La carga y el error van debajo de la lista: en la página 0 la lista está vacía y quedan bajo los filtros.
        if (state.loading != null) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        state.searchError?.let { message ->
            item { ErrorNotice(message = message, onRetry = viewModel::onRetrySearch) }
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

@Composable
private fun Filters(state: SearchUiState, viewModel: SearchViewModel) {
    val draft = state.draft
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CategoryFilter(state, viewModel)

        OutlinedTextField(
            value = draft.name,
            onValueChange = viewModel::onNameChanged,
            label = { Text("Nombre") },
            singleLine = true,
            supportingText = { Text("${draft.name.length}/$NAME_MAX_LENGTH") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.onSearch() }),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.status == StatusFilter.ENABLED,
                onClick = { viewModel.onStatusSelected(StatusFilter.ENABLED) },
                label = { Text("Habilitados") },
            )
            FilterChip(
                selected = draft.status == StatusFilter.DISABLED,
                onClick = { viewModel.onStatusSelected(StatusFilter.DISABLED) },
                label = { Text("Deshabilitados") },
            )
        }

        // "Atiende" y no "tiene turnos": el filtro mira los horarios semanales, no los turnos libres (DP-01 del catálogo).
        SelectField(
            label = "Atiende los...",
            selected = draft.day?.label ?: "Cualquier día",
            options = listOf<Pair<Weekday?, String>>(null to "Cualquier día") + Weekday.entries.map { it to it.label },
            onSelected = viewModel::onDaySelected,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectField(
                label = "Desde",
                selected = draft.from ?: ANY_TIME,
                options = timeOptions(fromOptions()),
                onSelected = viewModel::onFromSelected,
                enabled = draft.day != null,
                modifier = Modifier.weight(1f),
            )
            SelectField(
                label = "Hasta",
                selected = draft.to ?: ANY_TIME,
                options = timeOptions(toOptions()),
                onSelected = viewModel::onToSelected,
                enabled = draft.day != null,
                modifier = Modifier.weight(1f),
            )
        }
        state.timeRangeError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        // Habilitado aunque haya una carga en curso: una búsqueda nueva la reemplaza (7a).
        Button(onClick = viewModel::onSearch, enabled = state.canSearch, modifier = Modifier.fillMaxWidth()) {
            Text("Buscar")
        }
    }
}

@Composable
private fun CategoryFilter(state: SearchUiState, viewModel: SearchViewModel) {
    val selected = state.categories.firstOrNull { it.id == state.draft.categoryId }
    SelectField(
        label = "Categoría",
        selected = when {
            state.categoriesLoading -> "Cargando categorías..."
            selected != null -> categoryLabel(selected.name, selected.enabled)
            else -> "Todas"
        },
        options = listOf<Pair<Long?, String>>(null to "Todas") +
            state.categories.map { it.id to categoryLabel(it.name, it.enabled) },
        onSelected = viewModel::onCategorySelected,
        enabled = state.categories.isNotEmpty(),
    )
    state.categoriesError?.let { cause ->
        // 1a: la búsqueda sigue andando sin el filtro de categoría.
        ErrorNotice(message = "No se pudieron cargar las categorías", hint = cause, onRetry = viewModel::onRetryCategories)
    }
}

private const val ANY_TIME = "Cualquier hora"

private fun timeOptions(times: List<String>): List<Pair<String?, String>> =
    listOf<Pair<String?, String>>(null to ANY_TIME) + times.map { it to it }

/** Un selector con API estable de Material 3 (un botón y un `DropdownMenu`), sin `ExposedDropdownMenuBox`. */
@Composable
private fun <T> SelectField(
    label: String,
    selected: String,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    // Si el menú está abierto es estado de la vista, no del negocio: por eso `remember` y no el ViewModel.
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(selected, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, text) ->
                    DropdownMenuItem(
                        text = { Text(text) },
                        onClick = {
                            expanded = false
                            onSelected(value)
                        },
                    )
                }
            }
        }
    }
}

/** Un profesional. Solo uno habilitado se puede tocar (paso 8); a uno deshabilitado no se le pone `onClick`. */
@Composable
private fun ProfessionalRow(professional: Professional, onClick: () -> Unit) {
    if (professional.enabled) {
        Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) { ProfessionalInfo(professional) }
    } else {
        Card(modifier = Modifier.fillMaxWidth()) { ProfessionalInfo(professional) }
    }
}

@Composable
private fun ProfessionalInfo(professional: Professional) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("${professional.firstName} ${professional.lastName}", style = MaterialTheme.typography.titleMedium)
        Text(
            categoryLabel(professional.category.name, professional.category.enabled),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!professional.enabled) {
            // Se ve pero no se puede reservar: turnos respondería PROFESSIONAL_DISABLED (CU-04, paso 8).
            Text("No está atendiendo", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}
