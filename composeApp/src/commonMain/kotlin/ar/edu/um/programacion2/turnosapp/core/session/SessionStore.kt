package ar.edu.um.programacion2.turnosapp.core.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** La sesión abierta: solo el JWT. Su `toString()` no lo muestra (DPA-10). */
data class Session(val token: String) {
    override fun toString(): String = "Session(token=***)"
}

/**
 * El JWT de la sesión, solo en memoria (DPA-03). Vive en el `AppContainer`, que se crea una vez por proceso. `App`
 * observa [session] y cambia de pantalla: al login sin sesión y a la principal con sesión. Ningún ViewModel navega.
 *
 * Supuesto de hilos: [save], [clear] y [expire] se llaman desde el hilo principal (los pedidos salen de
 * `viewModelScope` y Ktor reanuda en el mismo dispatcher), por eso [expire] compara y después escribe sin sincronizar.
 * Si alguna vez se llaman desde otro hilo, hay que hacerlo atómico: por ejemplo, un solo `MutableStateFlow` con la
 * sesión y el aviso, actualizado con `update`.
 */
class SessionStore {
    private val _session = MutableStateFlow<Session?>(null)
    private val _expired = MutableStateFlow(false)

    /** La sesión actual, o `null` si no hay. */
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** Si la última sesión terminó porque un servicio rechazó el token (CU-03), para el aviso del login. */
    val expired: StateFlow<Boolean> = _expired.asStateFlow()

    /** El token para el header `Authorization`, o `null`. */
    val token: String? get() = _session.value?.token

    /** Abre la sesión con el token del login (CU-02). El aviso de sesión vencida deja de valer. */
    fun save(token: String) {
        _expired.value = false
        _session.value = Session(token)
    }

    /** "Cerrar sesión" (CU-03): olvida el token, sin aviso. */
    fun clear() {
        _expired.value = false
        _session.value = null
    }

    /**
     * Un pedido autenticado respondió 401 (CU-03): cierra la sesión con el aviso. Recibe el token que llevaba ese
     * pedido y solo cierra la sesión si sigue siendo la actual: un 401 que llega tarde, de un pedido hecho antes de
     * cerrar sesión o con el token anterior a un login nuevo, no tiene que cerrar la sesión de ahora.
     */
    fun expire(rejectedToken: String) {
        if (_session.value?.token != rejectedToken) return
        _expired.value = true
        _session.value = null
    }
}
