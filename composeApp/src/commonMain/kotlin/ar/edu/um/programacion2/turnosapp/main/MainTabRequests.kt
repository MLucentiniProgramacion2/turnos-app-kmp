package ar.edu.um.programacion2.turnosapp.main

import ar.edu.um.programacion2.turnosapp.core.session.Session
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Las pestañas de [MainScreen], para pedir una desde una pantalla de detalle. */
enum class MainTab { SEARCH, RESERVATIONS, ACCOUNT }

/**
 * Un pedido de pestaña que deja una pantalla apilada encima de [MainScreen] (por ejemplo, "Ver mis reservas" en
 * CU-06) y que [MainScreen] atiende cuando vuelve a verse: la pantalla de detalle no conoce el `TabNavigator`, que
 * vive dentro de [MainScreen]. Vive en el `AppContainer`, una sola vez.
 *
 * El pedido guarda la sesión en la que se hizo: si al atenderlo la sesión ya no es esa (se cerró, venció o hay otro
 * login), se descarta. Así un pedido que quedó sin atender nunca cambia la pestaña de la sesión siguiente.
 */
class MainTabRequests(private val sessionStore: SessionStore) {

    /** Un pedido y la sesión en la que se hizo. No se muestra la sesión: su `toString()` ya oculta el token. */
    data class Pending(val tab: MainTab, val session: Session?)

    private val _pending = MutableStateFlow<Pending?>(null)

    /** El pedido sin atender, para que [MainScreen] lo observe. Se atiende con [take]. */
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    fun request(tab: MainTab) {
        _pending.value = Pending(tab, sessionStore.session.value)
    }

    /**
     * Atiende el pedido: lo borra y devuelve la pestaña, o `null` si no había o si es de otra sesión. La sesión se
     * compara por identidad: cada login crea una nueva.
     */
    fun take(): MainTab? {
        val pending = _pending.value ?: return null
        _pending.value = null
        val current = sessionStore.session.value
        return pending.tab.takeIf { current != null && pending.session === current }
    }
}
