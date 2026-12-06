package ar.edu.um.programacion2.turnosapp.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.auth.network.AuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.model.LoginRequest
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Lo que dibuja `LoginScreen` (CU-02). La contraseña está acá y no en un `rememberSaveable` de la pantalla, porque ese
 * estado lo puede guardar Android si mata el proceso (DPA-10); y se borra al mandar el pedido.
 */
data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    /**
     * Si debajo del error va "Escribí la contraseña de nuevo para reintentar": sin conexión, sin respuesta o un error del
     * servidor (no el 401). En el login no hay botón "Reintentar": reintentar es volver a ingresar, porque la contraseña
     * no se guarda ni para eso (DPA-10).
     */
    val showRetryHint: Boolean = false,
    /** El aviso "Tu sesión venció" (CU-03): sale de `SessionStore.expired`. */
    val sessionExpired: Boolean = false,
    /** Un aviso que no es un error: "Cuenta creada. Ya podés iniciar sesión" al volver del registro (CU-01). */
    val infoMessage: String? = null,
) {
    /** 2a: sin usuario o sin contraseña, el botón no manda nada. */
    val canSubmit: Boolean get() = username.isNotBlank() && password.isNotEmpty() && !isSubmitting

    /** El `toString()` de un `data class` mostraría la contraseña (DPA-10). */
    override fun toString(): String =
        "LoginUiState(username=$username, password=${if (password.isEmpty()) "" else "***"}, " +
            "isSubmitting=$isSubmitting, errorMessage=$errorMessage, showRetryHint=$showRetryHint, " +
            "sessionExpired=$sessionExpired, infoMessage=$infoMessage)"
}

/**
 * Iniciar sesión (CU-02). No navega: con el token guardado en [SessionStore], `App` reemplaza la pila por la pantalla
 * principal. Al volver del registro (CU-01) arranca con [initialUsername] cargado y, si [accountCreated], con el aviso.
 */
class LoginViewModel(
    private val authApi: AuthApiService,
    private val sessionStore: SessionStore,
    initialUsername: String = "",
    private val accountCreated: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LoginUiState(
            username = initialUsername,
            infoMessage = if (accountCreated) RegisterMessages.ACCOUNT_CREATED else null,
        ),
    )
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        // El aviso sigue a SessionStore: aparece si la sesión venció y desaparece al guardar un token nuevo. Al volver
        // del registro no se muestra: ya está el de la cuenta creada, y un solo aviso es más claro. SessionStore no se
        // toca: sigue siendo la única fuente del vencimiento.
        viewModelScope.launch {
            sessionStore.expired.collect { expired ->
                _uiState.update { it.copy(sessionExpired = expired && !accountCreated) }
            }
        }
    }

    fun onUsernameChanged(text: String) {
        _uiState.update { it.copy(username = text) }
    }

    fun onPasswordChanged(text: String) {
        _uiState.update { it.copy(password = text) }
    }

    fun onSubmit() {
        val state = _uiState.value
        if (!state.canSubmit) return
        val request = LoginRequest.of(username = state.username.trim(), password = state.password)
        // La contraseña sale del estado ya, antes del pedido: no queda ni mientras espera ni si la pantalla se cierra.
        _uiState.update {
            it.copy(password = "", isSubmitting = true, errorMessage = null, showRetryHint = false, infoMessage = null)
        }
        viewModelScope.launch {
            when (val result = authApi.authenticate(request)) {
                is ApiResult.Success -> {
                    sessionStore.save(result.value)
                    _uiState.update { it.copy(isSubmitting = false) }
                }
                is ApiResult.Failure -> {
                    val error = loginError(result.error)
                    _uiState.update {
                        it.copy(isSubmitting = false, errorMessage = error.message, showRetryHint = error.showRetryHint)
                    }
                }
            }
        }
    }
}

/** El mensaje de un error del login y si va la indicación de escribir la contraseña de nuevo para reintentar. */
data class LoginError(val message: String, val showRetryHint: Boolean)

const val WRONG_CREDENTIALS_MESSAGE = "Usuario o contraseña incorrectos"

/**
 * CU-02: el 401 y el 400 `VALIDATION_ERROR` (una contraseña de menos de 4 caracteres nunca es válida) son "usuario o
 * contraseña incorrectos", sin decir cuál: hay que corregir los datos. Este 401 no es una sesión vencida. El resto, el
 * mensaje común con la indicación de escribir la contraseña de nuevo y volver a ingresar (el login no tiene efectos:
 * reintentar es seguro).
 */
fun loginError(error: ApiError): LoginError = when {
    error is ApiError.Http && error.status == 401 -> LoginError(WRONG_CREDENTIALS_MESSAGE, showRetryHint = false)
    error is ApiError.Http && error.status == 400 && error.code == "VALIDATION_ERROR" ->
        LoginError(WRONG_CREDENTIALS_MESSAGE, showRetryHint = false)
    else -> LoginError(commonErrorMessage(error), showRetryHint = true)
}
