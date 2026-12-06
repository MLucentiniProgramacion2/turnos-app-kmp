package ar.edu.um.programacion2.turnosapp.account.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.auth.network.AuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.Account
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lo que dibuja la pestaña Cuenta (CU-03). La cuenta no se guarda en otro lado: se pide cada vez (DPA-16). */
data class AccountUiState(
    val account: Account? = null,
    val isLoading: Boolean = false,
    /** El error de `GET /api/account`, con "Reintentar". `null` en el 401: ahí `App` ya vuelve al login. */
    val errorMessage: String? = null,
)

/**
 * Ver la cuenta y cerrar sesión (CU-03). No navega: al cerrar sesión borra el token de [SessionStore] y `App`
 * reemplaza la pila por el login.
 */
class AccountViewModel(
    private val authApi: AuthApiService,
    private val sessionStore: SessionStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    /** La pestaña apareció: pide la cuenta. Si ya hay un pedido en curso (por ejemplo, al rotar), no manda otro. */
    fun onOpened() = load()

    fun onRetry() = load()

    /**
     * Siempre funciona, aunque la cuenta esté cargando o haya fallado: no depende de ella. `clear()` deja la sesión
     * cerrada sin el aviso de sesión vencida. Un pedido en curso se cancela cuando la pantalla principal sale de la pila
     * y este ViewModel se limpia.
     */
    fun onLogout() {
        sessionStore.clear()
    }

    private fun load() {
        if (_uiState.value.isLoading) return
        // La cuenta anterior sigue a la vista mientras se vuelve a pedir: no parpadea al volver a la pestaña.
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val result = authApi.account()) {
                is ApiResult.Success -> _uiState.update { it.copy(account = result.value, isLoading = false) }
                is ApiResult.Failure -> _uiState.update {
                    it.copy(account = null, isLoading = false, errorMessage = accountErrorMessage(result.error))
                }
            }
        }
    }
}

/**
 * CU-03, 2a. El 401 no tiene mensaje propio: el código compartido ya cerró la sesión con el aviso y `App` vuelve al
 * login. El resto (incluido el 400 de un usuario que ya no existe), el mensaje común con "Reintentar".
 */
fun accountErrorMessage(error: ApiError): String? =
    if (error is ApiError.Http && error.status == 401) null else commonErrorMessage(error)

/** "Nombre Apellido" con lo que venga; `null` si turnos no tiene ninguno de los dos. */
fun displayName(account: Account): String? =
    listOfNotNull(account.firstName, account.lastName)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .ifEmpty { null }
