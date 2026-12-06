package ar.edu.um.programacion2.turnosapp.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.auth.network.AuthApiService
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lo que dibuja `RegisterScreen` (CU-01). Las contraseñas están acá, nunca en un `rememberSaveable` (DPA-10). */
data class RegisterUiState(
    val form: RegisterForm = RegisterForm(),
    val fieldErrors: Map<RegisterField, String> = emptyMap(),
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    /** Si debajo del error general va "Escribí las contraseñas de nuevo para reintentar". */
    val showRetryHint: Boolean = false,
    /**
     * Evento de una sola vez: la cuenta se creó con este usuario. La pantalla vuelve al login con el usuario cargado y
     * avisa con [RegisterViewModel.onRegisteredHandled].
     */
    val registeredLogin: String? = null,
)

/** Registrarse (CU-01). No navega: la vuelta al login sale como [RegisterUiState.registeredLogin]. */
class RegisterViewModel(private val authApi: AuthApiService) : ViewModel() {

    private val _uiState = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    fun onLoginChanged(text: String) = edit(RegisterField.LOGIN) { it.copy(login = text) }
    fun onPasswordChanged(text: String) = edit(RegisterField.PASSWORD) { it.copy(password = text) }
    fun onPasswordConfirmationChanged(text: String) =
        edit(RegisterField.PASSWORD_CONFIRMATION) { it.copy(passwordConfirmation = text) }
    fun onFirstNameChanged(text: String) = edit(RegisterField.FIRST_NAME) { it.copy(firstName = text) }
    fun onLastNameChanged(text: String) = edit(RegisterField.LAST_NAME) { it.copy(lastName = text) }
    fun onEmailChanged(text: String) = edit(RegisterField.EMAIL) { it.copy(email = text) }
    fun onImageUrlChanged(text: String) = edit(RegisterField.IMAGE_URL) { it.copy(imageUrl = text) }

    /** Al cambiar un campo, su error deja de mostrarse: ya no corresponde a lo que está escrito. */
    private fun edit(field: RegisterField, change: (RegisterForm) -> RegisterForm) {
        _uiState.update { it.copy(form = change(it.form), fieldErrors = it.fieldErrors - field) }
    }

    fun onSubmit() {
        val state = _uiState.value
        if (state.isSubmitting) return
        val errors = validateRegistration(state.form)
        if (errors.isNotEmpty()) {
            // 3a: no se manda nada, y las contraseñas quedan (no hubo pedido).
            _uiState.update { it.copy(fieldErrors = errors, errorMessage = null, showRetryHint = false) }
            return
        }
        val request = state.form.toRequest()
        // Las contraseñas salen del estado ya, antes del pedido (DPA-10), como en el login.
        _uiState.update {
            it.copy(
                form = it.form.withoutPasswords(),
                fieldErrors = emptyMap(),
                isSubmitting = true,
                errorMessage = null,
                showRetryHint = false,
            )
        }
        viewModelScope.launch {
            when (val result = authApi.register(request)) {
                is ApiResult.Success -> _uiState.update { it.copy(isSubmitting = false, registeredLogin = request.login) }
                is ApiResult.Failure -> {
                    val failure = registerFailure(result.error)
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            fieldErrors = failure.fieldErrors,
                            errorMessage = failure.message,
                            showRetryHint = failure.showRetryHint,
                        )
                    }
                }
            }
        }
    }

    /** La pantalla ya volvió al login: el evento no se repite. */
    fun onRegisteredHandled() {
        _uiState.update { it.copy(registeredLogin = null) }
    }
}
