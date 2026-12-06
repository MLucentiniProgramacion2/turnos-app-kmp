package ar.edu.um.programacion2.turnosapp.main

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import ar.edu.um.programacion2.turnosapp.core.ui.NotYetAvailable
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabOptions

/** Pestaña Buscar. Todavía sin contenido: la búsqueda de profesionales es CU-04. */
object SearchTab : Tab {
    override val options: TabOptions
        @Composable
        get() {
            val icon = rememberVectorPainter(Icons.Default.Search)
            return remember { TabOptions(index = 0u, title = "Buscar", icon = icon) }
        }

    @Composable
    override fun Content() {
        NotYetAvailable()
    }
}

/** Pestaña Mis reservas. Todavía sin contenido: es CU-09. */
object MyReservationsTab : Tab {
    override val options: TabOptions
        @Composable
        get() {
            val icon = rememberVectorPainter(Icons.Default.Event)
            return remember { TabOptions(index = 1u, title = "Mis reservas", icon = icon) }
        }

    @Composable
    override fun Content() {
        NotYetAvailable()
    }
}
