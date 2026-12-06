package ar.edu.um.programacion2.turnosapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.um.programacion2.turnosapp.auth.ui.LoginScreen
import ar.edu.um.programacion2.turnosapp.main.MainScreen
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.CurrentScreen
import cafe.adriel.voyager.navigator.Navigator

/**
 * La raíz de la app: provee el [AppContainer] y elige la pila según la sesión (DPA-15). Es el único lugar que navega
 * por la sesión: sin sesión, el login; con sesión, la pantalla principal. Cada cambio reemplaza toda la pila, así
 * "atrás" nunca vuelve a una sesión anterior ni al login.
 */
@Composable
fun App(container: AppContainer) {
    CompositionLocalProvider(LocalAppContainer provides container) {
        MaterialTheme {
            val session by container.sessionStore.session.collectAsStateWithLifecycle()
            val loggedIn = session != null
            Navigator(screen = rootScreenFor(loggedIn)) { navigator ->
                // También corre después de que Voyager restaura la pila (por ejemplo, si Android mató el proceso
                // con la sesión abierta: la pila vuelve con la pantalla principal, pero el token ya no está).
                LaunchedEffect(loggedIn) {
                    if (!hasRootFor(navigator.items.firstOrNull(), loggedIn)) {
                        navigator.replaceAll(rootScreenFor(loggedIn))
                    }
                }
                CurrentScreen()
            }
        }
    }
}

/** La pantalla de abajo de la pila para ese estado de la sesión. */
internal fun rootScreenFor(loggedIn: Boolean): Screen = if (loggedIn) MainScreen() else LoginScreen()

/** Si la pila ya empieza con la pantalla que corresponde (por ejemplo, el login con el registro apilado encima). */
internal fun hasRootFor(root: Screen?, loggedIn: Boolean): Boolean =
    if (loggedIn) root is MainScreen else root is LoginScreen
