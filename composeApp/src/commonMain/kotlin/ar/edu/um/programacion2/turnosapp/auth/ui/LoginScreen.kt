package ar.edu.um.programacion2.turnosapp.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.core.ui.LoadingButton
import ar.edu.um.programacion2.turnosapp.core.ui.SESSION_EXPIRED_MESSAGE
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

/**
 * Iniciar sesión (CU-02). La pantalla inicial cuando no hay sesión. Al volver del registro (CU-01) llega con el usuario
 * cargado y el aviso de la cuenta creada.
 */
class LoginScreen(
    private val prefilledUsername: String = "",
    private val accountCreated: Boolean = false,
) : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos LoginScreen compartirían
    // el ViewModel (medido en el issue #5). Con una key única, cada una tiene el suyo y se limpia al salir.
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val container = LocalAppContainer.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = viewModel {
            LoginViewModel(container.authApi, container.sessionStore, prefilledUsername, accountCreated)
        }
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        LoginContent(
            state = state,
            onUsernameChanged = viewModel::onUsernameChanged,
            onPasswordChanged = viewModel::onPasswordChanged,
            onSubmit = viewModel::onSubmit,
            onCreateAccount = { navigator.push(RegisterScreen()) },
        )
    }
}

@Composable
private fun LoginContent(
    state: LoginUiState,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onCreateAccount: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeContentPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Turnos", style = MaterialTheme.typography.headlineMedium)
        Text("Iniciá sesión con tu cuenta", style = MaterialTheme.typography.bodyLarge)

        if (state.sessionExpired) InfoCard(SESSION_EXPIRED_MESSAGE)
        state.infoMessage?.let { InfoCard(it) }

        OutlinedTextField(
            value = state.username,
            onValueChange = onUsernameChanged,
            label = { Text("Usuario") },
            singleLine = true,
            enabled = !state.isSubmitting,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
                autoCorrectEnabled = false,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = state.password,
            onValueChange = onPasswordChanged,
            label = { Text("Contraseña") },
            singleLine = true,
            enabled = !state.isSubmitting,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            // "Listo" en el teclado hace lo mismo que "Ingresar".
            keyboardActions = KeyboardActions(onDone = { if (state.canSubmit) onSubmit() }),
            modifier = Modifier.fillMaxWidth(),
        )

        LoadingButton(
            text = "Ingresar",
            loading = state.isSubmitting,
            enabled = state.canSubmit,
            onClick = onSubmit,
        )
        TextButton(
            onClick = onCreateAccount,
            enabled = !state.isSubmitting,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Crear cuenta")
        }

        state.errorMessage?.let { message ->
            // Sin "Reintentar": la contraseña se borra después de cada pedido (DPA-10), así que reintentar es escribirla
            // de nuevo y tocar "Ingresar".
            ErrorNotice(
                message = message,
                onRetry = null,
                hint = if (state.showRetryHint) "Escribí la contraseña de nuevo para reintentar" else null,
            )
        }
    }
}

/** Un aviso que no es un error: la sesión vencida o la cuenta recién creada. */
@Composable
private fun InfoCard(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Text(message, modifier = Modifier.padding(16.dp))
    }
}
