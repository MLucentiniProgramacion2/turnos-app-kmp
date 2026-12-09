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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.account.ui.AccountTab
import ar.edu.um.programacion2.turnosapp.catalog.ui.SearchTab
import ar.edu.um.programacion2.turnosapp.reservation.ui.MyReservationsTab
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.tab.CurrentTab
import cafe.adriel.voyager.navigator.tab.Tab
import cafe.adriel.voyager.navigator.tab.TabDisposable
import cafe.adriel.voyager.navigator.tab.TabNavigator

/**
 * La pantalla principal después del login (DPA-15): un `TabNavigator` con Buscar, Mis reservas y Cuenta, como el
 * `MainNavigationScreen` del repo de referencia. Las pantallas de detalle se apilan en el `Navigator` raíz, encima de
 * esta. Una pantalla de detalle pide una pestaña con `MainTabRequests` (por ejemplo, "Ver mis reservas"), y esta la
 * elige al volver a verse.
 */
class MainScreen : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos MainScreen compartirían
    // el estado (medido en el issue #5). Con una key única, cada una tiene el suyo y se limpia al salir.
    override val key: ScreenKey = uniqueScreenKey

    // Los ViewModels de las pestañas se crean acá, fuera del TabNavigator, para que sobrevivan a que se apile otra
    // pantalla encima (ver MainTabViewModels).
    @Composable
    override fun Content() {
        ProvideMainTabViewModels { Tabs() }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Tabs() {
        val tabs: List<Tab> = listOf(SearchTab, MyReservationsTab, AccountTab)
        val tabRequests = LocalAppContainer.current.mainTabRequests
        val pendingTab by tabRequests.pending.collectAsStateWithLifecycle()
        val reservationsViewModel = LocalMainTabViewModels.current.reservations
        TabNavigator(
            tab = SearchTab,
            // Libera las pestañas cada vez que el TabNavigator sale de la composición (al cerrar sesión, y también al
            // apilar una pantalla encima). Ya no guardan los ViewModels, que crea MainScreen (DPA-15); queda para que
            // ninguna pestaña conserve su estado de un usuario al siguiente (medido en el issue #5).
            tabDisposable = { TabDisposable(navigator = it, tabs = tabs) },
        ) { tabNavigator ->
            // Corre al volver a verse con un pedido sin atender, y si llega uno mientras está a la vista. "Ir a Mis
            // reservas" es un pedido del usuario: recarga la lista desde la página 0 aunque haya un error a la vista
            // (CU-09, paso 7). Si coincide con la recarga por volver a verse, el ViewModel no manda dos pedidos.
            LaunchedEffect(pendingTab) {
                if (pendingTab == null) return@LaunchedEffect
                tabRequests.take()?.let { tab ->
                    tabNavigator.current = tabFor(tab)
                    if (tab == MainTab.RESERVATIONS) reservationsViewModel.onReloadRequested()
                }
            }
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

private fun tabFor(tab: MainTab): Tab = when (tab) {
    MainTab.SEARCH -> SearchTab
    MainTab.RESERVATIONS -> MyReservationsTab
    MainTab.ACCOUNT -> AccountTab
}
