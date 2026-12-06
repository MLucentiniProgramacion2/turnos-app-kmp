package ar.edu.um.programacion2.turnosapp.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.core.ui.LoadingButton
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

/** Registrarse (CU-01). Se apila sobre `LoginScreen`; al crear la cuenta, vuelve al login con el usuario cargado. */
class RegisterScreen : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos RegisterScreen
    // compartirían el ViewModel (medido en el issue #5). Con una key única, cada una tiene el suyo y se limpia al salir.
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val container = LocalAppContainer.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = viewModel { RegisterViewModel(container.authApi) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        // El evento de una sola vez: la cuenta se creó. El login nuevo reemplaza la pila, así "atrás" no vuelve acá.
        LaunchedEffect(state.registeredLogin) {
            val login = state.registeredLogin ?: return@LaunchedEffect
            viewModel.onRegisteredHandled()
            navigator.replaceAll(LoginScreen(prefilledUsername = login, accountCreated = true))
        }

        RegisterContent(state = state, viewModel = viewModel, onBack = { navigator.pop() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegisterContent(state: RegisterUiState, viewModel: RegisterViewModel, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crear cuenta") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !state.isSubmitting) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val form = state.form
            val enabled = !state.isSubmitting
            FormField("Usuario", form.login, viewModel::onLoginChanged, state.fieldErrors[RegisterField.LOGIN], enabled,
                KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false))
            FormField("Contraseña", form.password, viewModel::onPasswordChanged,
                state.fieldErrors[RegisterField.PASSWORD], enabled,
                KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next), isPassword = true)
            FormField("Repetir contraseña", form.passwordConfirmation, viewModel::onPasswordConfirmationChanged,
                state.fieldErrors[RegisterField.PASSWORD_CONFIRMATION], enabled,
                KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next), isPassword = true)
            FormField("Nombre", form.firstName, viewModel::onFirstNameChanged,
                state.fieldErrors[RegisterField.FIRST_NAME], enabled,
                KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
            FormField("Apellido", form.lastName, viewModel::onLastNameChanged,
                state.fieldErrors[RegisterField.LAST_NAME], enabled,
                KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
            FormField("Email", form.email, viewModel::onEmailChanged, state.fieldErrors[RegisterField.EMAIL], enabled,
                KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false))
            FormField("URL de tu foto (opcional)", form.imageUrl, viewModel::onImageUrlChanged,
                state.fieldErrors[RegisterField.IMAGE_URL], enabled,
                KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                // "Listo" en el último campo hace lo mismo que "Registrarme".
                keyboardActions = KeyboardActions(onDone = { viewModel.onSubmit() }))

            LoadingButton(text = "Registrarme", loading = state.isSubmitting, enabled = enabled, onClick = viewModel::onSubmit)

            state.errorMessage?.let { message ->
                // Sin "Reintentar": las contraseñas se borran después de cada pedido (DPA-10), así que reintentar es
                // escribirlas de nuevo y tocar "Registrarme".
                ErrorNotice(
                    message = message,
                    onRetry = null,
                    hint = if (state.showRetryHint) "Escribí las contraseñas de nuevo para reintentar" else null,
                )
            }
        }
    }
}

@Composable
private fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    enabled: Boolean,
    keyboardOptions: KeyboardOptions,
    isPassword: Boolean = false,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = Modifier.fillMaxWidth(),
    )
}
