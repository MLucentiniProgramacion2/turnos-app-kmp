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

/** Iniciar sesión (CU-02). La pantalla inicial cuando no hay sesión. */
class LoginScreen : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos LoginScreen compartirían
    // el ViewModel (medido en el issue #5). Con una key única, cada una tiene el suyo y se limpia al salir.
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val container = LocalAppContainer.current
        val viewModel = viewModel { LoginViewModel(container.authApi, container.sessionStore) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        LoginContent(
            state = state,
            onUsernameChanged = viewModel::onUsernameChanged,
            onPasswordChanged = viewModel::onPasswordChanged,
            onSubmit = viewModel::onSubmit,
        )
    }
}

@Composable
private fun LoginContent(
    state: LoginUiState,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onSubmit: () -> Unit,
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

        if (state.sessionExpired) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Text(SESSION_EXPIRED_MESSAGE, modifier = Modifier.padding(16.dp))
            }
        }

        OutlinedTextField(
            value = state.username,
            onValueChange = onUsernameChanged,
            label = { Text("Usuario") },
            singleLine = true,
            enabled = !state.isSubmitting,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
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
