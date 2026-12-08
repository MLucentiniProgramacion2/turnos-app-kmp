package ar.edu.um.programacion2.turnosapp.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ar.edu.um.programacion2.turnosapp.account.ui.AccountTab
import ar.edu.um.programacion2.turnosapp.catalog.ui.SearchTab
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.tab.CurrentTab
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabDisposable
import cafe.adriel.voyager.navigator.tab.TabNavigator

/**
 * La pantalla principal después del login (DPA-15): un `TabNavigator` con Buscar, Mis reservas y Cuenta, como el
 * `MainNavigationScreen` del repo de referencia. Las pantallas de detalle se van a apilar en el `Navigator` raíz,
 * encima de esta.
 */
class MainScreen : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos MainScreen compartirían
    // el estado (medido en el issue #5). Con una key única, cada una tiene el suyo y se limpia al salir.
    override val key: ScreenKey = uniqueScreenKey

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val tabs: List<Tab> = listOf(SearchTab, MyReservationsTab, AccountTab)
        TabNavigator(
            tab = SearchTab,
            // Al salir MainScreen (cerrar sesión o vencimiento), Voyager solo libera la pestaña a la vista. Sin esto,
            // las otras conservarían su ViewModel con los datos del usuario anterior (Cuenta, y después Mis reservas)
            // para el próximo login. Medido en el issue #5.
            tabDisposable = { TabDisposable(navigator = it, tabs = tabs) },
        ) { tabNavigator ->
            Scaffold(
                topBar = {
                    TopAppBar(title = { Text(tabNavigator.current.options.title) })
                },
                bottomBar = {
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = tabNavigator.current.key == tab.key,
                                onClick = { tabNavigator.current = tab },
                                label = { Text(tab.options.title) },
                                icon = { tab.options.icon?.let { Icon(painter = it, contentDescription = null) } },
                            )
                        }
                    }
                },
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    CurrentTab()
                }
            }
        }
    }
}
