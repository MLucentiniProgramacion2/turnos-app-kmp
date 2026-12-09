package ar.edu.um.programacion2.turnosapp.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.account.ui.AccountViewModel
import ar.edu.um.programacion2.turnosapp.catalog.ui.SearchViewModel
import ar.edu.um.programacion2.turnosapp.reservation.ui.MyReservationsViewModel

/**
 * Los ViewModels de las pestañas, creados por [MainScreen] y no por cada pestaña (DPA-15). Viven en el
 * `ViewModelStore` de [MainScreen], que dura mientras [MainScreen] está en la pila, también tapada por una pantalla de
 * detalle. Si los creara cada pestaña, se perderían cada vez que se apila algo encima: Voyager saca el `TabNavigator` de
 * la composición y libera las pestañas (medido en el issue #9: Buscar perdía los filtros al volver de la
 * disponibilidad). Al cerrar sesión o vencer, `App` saca [MainScreen] de la pila y se limpian con ella.
 */
class MainTabViewModels(
    val search: SearchViewModel,
    val reservations: MyReservationsViewModel,
    val account: AccountViewModel,
)

/** Cómo llegan los [MainTabViewModels] a cada pestaña. */
val LocalMainTabViewModels = staticCompositionLocalOf<MainTabViewModels> {
    error("Faltan los ViewModels de las pestañas: MainScreen los provee")
}

/**
 * Crea los ViewModels de las pestañas con el `ViewModelStore` de la pantalla que lo llama ([MainScreen], fuera del
 * `TabNavigator`) y se los provee a [content]. Crearlos no pide nada: cada pestaña pide al aparecer.
 */
@Composable
fun ProvideMainTabViewModels(content: @Composable () -> Unit) {
    val container = LocalAppContainer.current
    val search = viewModel { SearchViewModel(container.catalogApi) }
    val reservations = viewModel { MyReservationsViewModel(container.reservationApi) }
    val account = viewModel { AccountViewModel(container.authApi, container.catalogApi, container.sessionStore) }
    // El mismo objeto mientras no cambien los ViewModels: un objeto nuevo en un staticCompositionLocalOf recompondría
    // todas las pestañas.
    val viewModels = remember(search, reservations, account) { MainTabViewModels(search, reservations, account) }
    CompositionLocalProvider(LocalMainTabViewModels provides viewModels, content = content)
}
