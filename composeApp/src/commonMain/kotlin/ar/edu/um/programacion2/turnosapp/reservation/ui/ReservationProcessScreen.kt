@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ar.edu.um.programacion2.turnosapp.LocalAppContainer
import ar.edu.um.programacion2.turnosapp.core.time.formatCountdown
import ar.edu.um.programacion2.turnosapp.core.time.formatDayLabelWithYear
import ar.edu.um.programacion2.turnosapp.core.time.formatTime
import ar.edu.um.programacion2.turnosapp.core.ui.ErrorNotice
import ar.edu.um.programacion2.turnosapp.core.ui.LoadingButton
import ar.edu.um.programacion2.turnosapp.main.MainScreen
import ar.edu.um.programacion2.turnosapp.main.MainTab
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlin.time.ExperimentalTime

/**
 * El seguimiento de un proceso de reserva (CU-07), con el teléfono (CU-08) y la cancelación (CU-10). Solo lleva el
 * `id`: Voyager guarda la pantalla para restaurarla, y con el `id` alcanza para volver a consultarlo.
 */
class ReservationProcessScreen(private val processId: String) : Screen {
    // Voyager guarda el ViewModel por key, y la key por defecto es el nombre de la clase: dos procesos compartirían el
    // estado (medido en el issue #5). Con una key única, cada uno tiene el suyo.
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val container = LocalAppContainer.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = viewModel { ReservationProcessViewModel(processId, container.reservationApi, container.clock) }
        val state by viewModel.uiState.collectAsStateWithLifecycle()

        // Visible: la pantalla está arriba de la pila y la actividad, en primer plano. Se detiene al quedar tapada (sale
        // de la composición), al ir a segundo plano y al rotar (3g). El ViewModel decide si consulta.
        LifecycleStartEffect(Unit) {
            viewModel.onVisible()
            onStopOrDispose { viewModel.onHidden() }
        }

        ReservationProcessContent(
            state = state,
            onPhoneChanged = viewModel::onPhoneChanged,
            onSubmitPhone = viewModel::onSubmitPhone,
            cancelActions = CancelActions(
                onRequested = viewModel::onCancelRequested,
                onReasonChanged = viewModel::onReasonChanged,
                onConfirmed = viewModel::onCancelConfirmed,
                onDismissed = viewModel::onCancelDismissed,
                onRefresh = viewModel::onRefresh,
            ),
            onBack = { navigator.pop() },
            onMyReservations = {
                // El pedido primero, así MainScreen lo encuentra al volver a verse.
                container.mainTabRequests.request(MainTab.RESERVATIONS)
                navigator.popUntil { it is MainScreen }
            },
        )
    }
}

/** Los eventos de CU-10, juntos para no alargar la lista de parámetros. */
private class CancelActions(
    val onRequested: () -> Unit,
    val onReasonChanged: (String) -> Unit,
    val onConfirmed: () -> Unit,
    val onDismissed: () -> Unit,
    val onRefresh: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReservationProcessContent(
    state: ReservationProcessUiState,
    onPhoneChanged: (String) -> Unit,
    onSubmitPhone: () -> Unit,
    cancelActions: CancelActions,
    onBack: () -> Unit,
    onMyReservations: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reserva") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = state.canLeave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val process = state.process
            if (process != null) {
                AppointmentCard(process)
                ProcessStatusBlock(state, process)
                if (state.showPhoneForm) PhoneForm(state, onPhoneChanged, onSubmitPhone)
                // Fuera del formulario: el resultado de un envío se ve aunque el estado ya no pida el teléfono.
                val phoneMessage = state.phoneMessage
                if (phoneMessage != null && state.stop == null) ErrorNotice(message = phoneMessage, onRetry = null)
                CancelOutcome(state, cancelActions, onMyReservations)
                if (state.canCancel) {
                    OutlinedButton(onClick = cancelActions.onRequested, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancelar reserva")
                    }
                }
                if (state.cancelDialogOpen) CancelDialog(state, process, cancelActions)
            }
            when (state.stop) {
                ProcessStop.NOT_FOUND -> StopNotice(NOT_FOUND_TEXT, onMyReservations)
                ProcessStop.TIMED_OUT -> StopNotice(TIMED_OUT_TEXT, onMyReservations)
                // Sin mensaje propio: App vuelve al login.
                ProcessStop.SESSION_ENDED -> Unit
                null -> if (process == null && state.pollProblem == null) {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.pollProblem?.let { ErrorNotice(message = pollProblemText(it), onRetry = null) }
        }
    }
}

@Composable
private fun AppointmentCard(process: ReservationProcess) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${process.professional.firstName} ${process.professional.lastName}", style = MaterialTheme.typography.titleLarge)
            Text(process.professional.categoryName, style = MaterialTheme.typography.bodyMedium)
            Text(formatDayLabelWithYear(process.appointment.date), style = MaterialTheme.typography.titleMedium)
            Text(
                "De ${formatTime(process.appointment.startTime)} a ${formatTime(process.appointment.endTime)}",
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun ProcessStatusBlock(state: ReservationProcessUiState, process: ReservationProcess) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(processStatusText(process), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        processDetails(process).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        val remaining = state.remaining
        if (state.showCountdown && remaining != null) {
            Text("Tiempo para completar la reserva: ${formatCountdown(remaining)}", style = MaterialTheme.typography.bodyLarge)
        }
        state.timeNotices.forEach {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

/**
 * CU-08. El campo toma el valor del estado, nunca de `rememberSaveable` (DPA-10: quedaría en el `Bundle` del
 * sistema). Mientras se envía, el campo ya está vacío y deshabilitado, y "Enviar" muestra el indicador.
 */
@Composable
private fun PhoneForm(state: ReservationProcessUiState, onPhoneChanged: (String) -> Unit, onSubmitPhone: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.phone,
            onValueChange = onPhoneChanged,
            label = { Text("Teléfono") },
            singleLine = true,
            enabled = !state.isSubmittingPhone,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Send,
                autoCorrectEnabled = false,
            ),
            // "Enviar" en el teclado hace lo mismo que el botón.
            keyboardActions = KeyboardActions(onSend = { if (state.canSubmitPhone) onSubmitPhone() }),
            modifier = Modifier.fillMaxWidth(),
        )
        LoadingButton(
            text = "Enviar",
            loading = state.isSubmittingPhone,
            onClick = onSubmitPhone,
            enabled = state.canSubmitPhone,
        )
        if (state.isSubmittingPhone) {
            Text(SENDING_PHONE_TEXT, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * CU-10, fuera del diálogo: el mensaje de la última cancelación que falló (con el diálogo cerrado), el aviso de que
 * todavía figura confirmada, el error de una relectura, "Actualizar" e "Ir a Mis reservas".
 */
@Composable
private fun CancelOutcome(state: ReservationProcessUiState, actions: CancelActions, onMyReservations: () -> Unit) {
    if (state.cancelDialogOpen || state.stop != null) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.cancelMessage?.let { ErrorNotice(message = it, onRetry = null) }
        if (state.stillConfirmed) Text(STILL_CONFIRMED_TEXT, style = MaterialTheme.typography.bodyMedium)
        state.refreshMessage?.let { ErrorNotice(message = it, onRetry = null) }
        if (state.showRefresh || state.isRefreshing) {
            LoadingButton(
                text = "Actualizar",
                loading = state.isRefreshing,
                onClick = actions.onRefresh,
                enabled = state.canRefresh,
            )
        }
        if (state.showMyReservations) {
            OutlinedButton(onClick = onMyReservations, modifier = Modifier.fillMaxWidth()) { Text("Ir a Mis reservas") }
        }
    }
}

/**
 * CU-10, paso 1. El campo toma el valor del estado, nunca de `rememberSaveable` (DPA-10: quedaría en el `Bundle` del
 * sistema), y sin autocorrección, como el teléfono. Tocar afuera no lo cierra (se perdería el motivo); "atrás" y
 * "Volver", sí, salvo mientras se manda.
 */
@Composable
private fun CancelDialog(state: ReservationProcessUiState, process: ReservationProcess, actions: CancelActions) {
    AlertDialog(
        onDismissRequest = actions.onDismissed,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(cancelQuestion(process), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.reason,
                    onValueChange = actions.onReasonChanged,
                    label = { Text("Motivo (opcional)") },
                    enabled = !state.isCancelling,
                    maxLines = 4,
                    supportingText = { Text("${state.reason.length}/$CANCEL_REASON_MAX_LENGTH") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.isCancelling) Text(CANCELLING_TEXT, style = MaterialTheme.typography.bodyMedium)
                state.cancelMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                if (state.reasonCleared) Text(REASON_CLEARED_TEXT, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            LoadingButton(
                text = if (state.cancelMessage != null) "Reintentar" else "Cancelar reserva",
                loading = state.isCancelling,
                onClick = actions.onConfirmed,
                enabled = state.canConfirmCancel,
            )
        },
        dismissButton = {
            Row {
                // "Actualizar" solo si puede que se haya cancelado: relee el proceso (CU-10).
                if (state.cancelUncertain) {
                    TextButton(onClick = actions.onRefresh, enabled = state.canRefresh) { Text("Actualizar") }
                }
                TextButton(onClick = actions.onDismissed, enabled = !state.isCancelling) { Text("Volver") }
            }
        },
    )
}

@Composable
private fun StopNotice(message: String, onMyReservations: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ErrorNotice(message = message, onRetry = null)
        OutlinedButton(onClick = onMyReservations, modifier = Modifier.fillMaxWidth()) { Text("Ir a Mis reservas") }
    }
}
