package ar.edu.um.programacion2.turnosapp.account.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import ar.edu.um.programacion2.turnosapp.core.ui.NotYetAvailable
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabOptions

/** Pestaña Cuenta. Todavía sin contenido: ver la cuenta y cerrar sesión es CU-03. */
object AccountTab : Tab {
    override val options: TabOptions
        @Composable
        get() {
            val icon = rememberVectorPainter(Icons.Default.AccountCircle)
            return remember { TabOptions(index = 2u, title = "Cuenta", icon = icon) }
        }

    @Composable
    override fun Content() {
        NotYetAvailable()
    }
}
