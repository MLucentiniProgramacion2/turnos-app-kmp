@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage
import ar.edu.um.programacion2.turnosapp.core.ui.limitUtf16
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import ar.edu.um.programacion2.turnosapp.reservation.network.model.ReservationProcess
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Por qué se dejó de consultar sin un resultado del proceso. */
enum class ProcessStop {
    /** 3d y 3e: pasó el plazo con el proceso intermedio. */
    TIMED_OUT,

    /** 3b de CU-07 y el `404` de CU-08: `404 RESERVATION_PROCESS_NOT_FOUND`. */
    NOT_FOUND,

    /** 3c: `401`. `App` ya vuelve al login: no se muestra nada propio. */
    SESSION_ENDED,
}

/** 3a: por qué falló la última consulta (DPA-04). En los dos casos se sigue consultando. */
enum class PollProblem {
    /** No se pudo conectar o no respondió a tiempo: el pedido puede no haber llegado. */
    NO_CONNECTION,

    /** Turnos respondió, pero con un error (salvo el `404` de 3b y el `401` de 3c) o con algo que no se puede leer. */
    ERROR_RESPONSE,
}

/** Lo que dibuja la pantalla del proceso (CU-07, CU-08 y CU-10). */
data class ReservationProcessUiState(
    /** El último proceso leído, o `null` si todavía no se pudo leer. */
    val process: ReservationProcess? = null,
    /** 3a: la última consulta falló, y por qué. Se sigue consultando y el aviso se va con la primera que responde. */
    val pollProblem: PollProblem? = null,
    /** Lo que falta hasta `expiresAt`, nunca negativo; `null` si el proceso no tiene `expiresAt`. */
    val remaining: Duration? = null,
    val stop: ProcessStop? = null,
    /** CU-08: lo escrito en el campo del teléfono. Sale del estado al mandarlo (DPA-10). */
    val phone: String = "",
    val isSubmittingPhone: Boolean = false,
    /** CU-08: el resultado del último envío que falló (o el teléfono inválido); se va al mandar otro o al cambiar el estado. */
    val phoneMessage: String? = null,
    /** CU-08: turnos respondió `409 RESERVATION_EXPIRED`. Desde ahí el formulario no vuelve (decisión 7c). */
    val phoneDeadlinePassed: Boolean = false,
    /** CU-10: el diálogo de cancelar a la vista. */
    val cancelDialogOpen: Boolean = false,
    /** CU-10: lo escrito en el motivo. Sale del estado al mandar (DPA-10). */
    val reason: String = "",
    val isCancelling: Boolean = false,
    /**
     * CU-10: el resultado de la última cancelación que falló. Con el diálogo abierto se ve adentro; cerrado, en la
     * pantalla (el de un resultado incierto o el que llevó a releer).
     */
    val cancelMessage: String? = null,
    /**
     * CU-10: la última cancelación puede haberse aplicado (sin respuesta, `CANCELLATION_OUTCOME_UNKNOWN`, `500`, `502`
     * o un error desconocido). Se va con otro envío o con una relectura que muestra otro estado.
     */
    val cancelUncertain: Boolean = false,
    /**
     * CU-10: la última cancelación respondió `409 RESERVATION_NOT_CANCELLABLE`. Decide qué dice la relectura si la
     * sigue mostrando confirmada. Se va con lo mismo que el mensaje: al abrir el diálogo, al mandar otra o si corta.
     */
    val notCancellable: Boolean = false,
    /** CU-10: el envío que falló llevaba motivo y el diálogo sigue abierto. Se va al escribir, mandar o cerrar. */
    val reasonCleared: Boolean = false,
    /** CU-10: una relectura del proceso en curso ("Actualizar" o la de un `409`, `500` o `502`). */
    val isRefreshing: Boolean = false,
    /** CU-10: después de un resultado incierto, la relectura la sigue mostrando confirmada ([STILL_CONFIRMED_TEXT]). */
    val stillConfirmed: Boolean = false,
    /** CU-10: la última relectura falló. */
    val refreshMessage: String? = null,
) {
    /** El proceso pide el teléfono: `PHONE_REQUESTED` o, después de un rechazo, `PHONE_REJECTED`. */
    private val phoneRequested: Boolean
        get() = process?.status == ProcessStatus.PHONE_REQUESTED || process?.status == ProcessStatus.PHONE_REJECTED

    /**
     * El formulario del teléfono a la vista: lo pide el estado (aunque la cuenta esté en cero, decisión 7c), no se
     * cortó y turnos no dijo que venció. Mientras se envía sigue a la vista, con el campo vacío y deshabilitado.
     */
    val showPhoneForm: Boolean
        get() = stop == null && !phoneDeadlinePassed && (phoneRequested || isSubmittingPhone)

    /**
     * La flecha "atrás" habilitada: no hay un envío del teléfono en curso. Salir de la pantalla destruye el ViewModel y
     * cancela el envío sin saber si llegó a turnos (CU-08, 3d). El "atrás" del sistema sigue andando, como en CU-06.
     */
    val canLeave: Boolean get() = !isSubmittingPhone && !isCancelling

    /** CU-10: "Cancelar reserva" a la vista: el proceso está confirmado según la última lectura y no se cortó. */
    val canCancel: Boolean
        get() = process?.status == ProcessStatus.CONFIRMED && stop == null && !isCancelling && !cancelDialogOpen

    /** CU-10: el botón del diálogo habilitado. Un motivo vacío también se manda: es cancelar sin motivo. */
    val canConfirmCancel: Boolean get() = cancelDialogOpen && !isCancelling

    /** CU-10: "Actualizar" a la vista fuera del diálogo: un resultado incierto o una relectura que falló. */
    val showRefresh: Boolean
        get() = !cancelDialogOpen && stop == null && (cancelUncertain || refreshMessage != null)

    val canRefresh: Boolean get() = !isRefreshing && !isCancelling

    /**
     * CU-10: "Ir a Mis reservas" fuera del diálogo (el pedido explícito de CU-09, que recarga la lista): después de un
     * resultado incierto, porque "Actualizar" relee solo lo local y Mis reservas converge con la cátedra; o después de
     * un `409` cuya relectura la sigue mostrando confirmada, la discrepancia que corrige Mis reservas.
     */
    val showMyReservations: Boolean
        get() = !cancelDialogOpen && stop == null && !isCancelling &&
            (cancelUncertain || (notCancellable && !isRefreshing && process?.status == ProcessStatus.CONFIRMED))

    /** "Enviar" habilitado: el formulario a la vista, sin un envío en curso y con algo escrito. */
    val canSubmitPhone: Boolean get() = showPhoneForm && !isSubmittingPhone && phone.isNotBlank()

    /** La cuenta regresiva a la vista: hay `expiresAt`, el proceso sigue intermedio, no se cortó y no venció en turnos. */
    val showCountdown: Boolean
        get() = remaining != null && process?.status?.isSettled == false && stop == null && !phoneDeadlinePassed

    /** 3f: la cuenta llegó a cero con el proceso intermedio. */
    val countdownOver: Boolean get() = showCountdown && remaining == Duration.ZERO

    /**
     * Los avisos del vencimiento (3f de CU-07 y decisión 7c): después de `409 RESERVATION_EXPIRED`, que venció y que se
     * espera a la cátedra; con la cuenta en cero, "podés intentar enviarlo igual" si el formulario está a la vista, o
     * el texto de 3f si no.
     */
    val timeNotices: List<String>
        get() = when {
            stop != null || process?.status?.isSettled != false -> emptyList()
            phoneDeadlinePassed -> listOf(PHONE_DEADLINE_PASSED_TEXT, COUNTDOWN_OVER_TEXT)
            countdownOver && showPhoneForm -> listOf(PHONE_COUNTDOWN_OVER_TEXT)
            countdownOver -> listOf(COUNTDOWN_OVER_TEXT)
            else -> emptyList()
        }

    // El teléfono y el motivo son datos personales (DPA-10): no van a ningún toString().
    override fun toString(): String =
        "ReservationProcessUiState(process=$process, pollProblem=$pollProblem, remaining=$remaining, stop=$stop, " +
            "phone=***, isSubmittingPhone=$isSubmittingPhone, phoneMessage=$phoneMessage, " +
            "phoneDeadlinePassed=$phoneDeadlinePassed, cancelDialogOpen=$cancelDialogOpen, reason=***, " +
            "isCancelling=$isCancelling, cancelMessage=$cancelMessage, cancelUncertain=$cancelUncertain, " +
            "notCancellable=$notCancellable, " +
            "reasonCleared=$reasonCleared, isRefreshing=$isRefreshing, stillConfirmed=$stillConfirmed, " +
            "refreshMessage=$refreshMessage)"
}

/**
 * Seguir el proceso de reserva (CU-07, DPA-08), informar el teléfono (CU-08) y cancelar una reserva confirmada (CU-10).
 * Consulta cada 2 s solo mientras la pantalla se ve ([onVisible] y [onHidden]) y corta en `CONFIRMED` o un estado
 * final, en `expiresAt` + 1 minuto o a los 12 minutos sin `expiresAt` ([pollDecision]). Un error no corta. La cuenta
 * regresiva se recalcula cada segundo con el [clock]; no se descuenta. Mientras se envía el teléfono, la consulta se
 * pausa. Cancelar no consulta periódicamente: el proceso confirmado ya no se sigue, y se relee una vez si hace falta.
 */
class ReservationProcessViewModel(
    private val processId: String,
    private val reservationApi: ReservationApiService,
    private val clock: Clock,
) : ViewModel() {

    /** Para el corte sin `expiresAt` (3e): cuándo se creó el ViewModel, no cuándo volvió a verse la pantalla. */
    private val openedAt: Instant = clock.now()

    private val _uiState = MutableStateFlow(ReservationProcessUiState())
    val uiState: StateFlow<ReservationProcessUiState> = _uiState.asStateFlow()

    private var pollJob: Job? = null
    private var tickJob: Job? = null
    private var phoneJob: Job? = null
    private var cancelJob: Job? = null

    /** CU-10: una sola lectura, nunca la consulta periódica (el proceso confirmado ya no se sigue). */
    private var refreshJob: Job? = null

    /** La pantalla se ve: al terminar un envío del teléfono, la consulta se reanuda solo si se ve. */
    private var visible = false

    /** Cuándo respondió (bien o mal) la última consulta, para no repetirla antes de tiempo al volver a verse. */
    private var lastAnswerAt: Instant? = null

    /** Ya no hay nada que consultar: el proceso se asentó o se cortó. */
    private val finished: Boolean
        get() = _uiState.value.stop != null || _uiState.value.process?.status?.isSettled == true

    /**
     * La pantalla empezó a verse (3g). Si no había cortado, consulta y sigue cada 2 s, y arranca la cuenta regresiva.
     * Consulta en el momento, salvo que la última respuesta sea de hace menos de 2 s (por ejemplo, al rotar): ahí
     * espera lo que falta, así rotar no agrega consultas. Con un envío del teléfono en curso no consulta: la consulta
     * se reanuda con su respuesta.
     */
    fun onVisible() {
        visible = true
        if (finished) return
        if (phoneJob?.isActive != true) startPolling()
        if (tickJob?.isActive != true) tickJob = viewModelScope.launch { tickLoop() }
    }

    /**
     * La pantalla dejó de verse (otra encima, la app en segundo plano o rotando): se pausan la consulta y la cuenta. Un
     * envío del teléfono en curso sigue: cortarlo dejaría sin saber si llegó.
     */
    fun onHidden() {
        visible = false
        pollJob?.cancel()
        pollJob = null
        tickJob?.cancel()
        tickJob = null
    }

    /** CU-08: lo escrito en el campo. Con un envío en curso el campo está deshabilitado. */
    fun onPhoneChanged(text: String) {
        if (_uiState.value.isSubmittingPhone) return
        _uiState.update { it.copy(phone = text) }
    }

    /**
     * CU-08: manda el teléfono. Si no cumple la regla de turnos, no manda nada y lo deja escrito para corregirlo. Si la
     * cumple, lo saca del estado antes de mandarlo (DPA-10), pausa la consulta (una respuesta vieja volvería a mostrar
     * el formulario) y la reanuda con la respuesta.
     */
    fun onSubmitPhone() {
        val state = _uiState.value
        if (!state.canSubmitPhone) return
        val phone = state.phone
        if (!isValidPhone(phone)) {
            _uiState.update { it.copy(phoneMessage = INVALID_PHONE_TEXT) }
            return
        }
        pollJob?.cancel()
        pollJob = null
        _uiState.update { it.copy(phone = "", isSubmittingPhone = true, phoneMessage = null) }
        phoneJob = viewModelScope.launch {
            when (val result = reservationApi.submitPhone(processId, phone)) {
                is ApiResult.Success -> {
                    lastAnswerAt = clock.now()
                    _uiState.update {
                        it.copy(
                            process = result.value,
                            isSubmittingPhone = false,
                            pollProblem = null,
                            remaining = remainingOf(result.value),
                        )
                    }
                }
                is ApiResult.Failure -> onPhoneFailure(phoneSubmitFailure(result.error))
            }
            phoneJob = null
            if (visible && !finished) {
                startPolling()
            } else if (finished) {
                stopTicking()
            }
        }
    }

    private fun onPhoneFailure(failure: PhoneFailure) {
        val stop = when (failure.effect) {
            PhoneFailureEffect.NOT_FOUND -> ProcessStop.NOT_FOUND
            PhoneFailureEffect.SESSION_ENDED -> ProcessStop.SESSION_ENDED
            else -> null
        }
        // Releer en el momento (DPA-12): la próxima consulta sale sin esperar los 2 s.
        if (failure.effect == PhoneFailureEffect.REREAD || failure.effect == PhoneFailureEffect.DEADLINE_PASSED) {
            lastAnswerAt = null
        }
        _uiState.update {
            it.copy(
                isSubmittingPhone = false,
                phoneMessage = failure.message,
                phoneDeadlinePassed = it.phoneDeadlinePassed || failure.effect == PhoneFailureEffect.DEADLINE_PASSED,
                stop = it.stop ?: stop,
            )
        }
    }

    /** CU-10: "Cancelar reserva" abre el diálogo con el motivo vacío. */
    fun onCancelRequested() {
        if (!_uiState.value.canCancel) return
        _uiState.update {
            it.copy(
                cancelDialogOpen = true,
                reason = "",
                cancelMessage = null,
                notCancellable = false,
                refreshMessage = null,
                reasonCleared = false,
            )
        }
    }

    /** CU-10: lo escrito en el motivo, recortado al límite de turnos. Con un envío en curso no cambia. */
    fun onReasonChanged(text: String) {
        val state = _uiState.value
        if (!state.cancelDialogOpen || state.isCancelling) return
        _uiState.update { it.copy(reason = limitUtf16(text, CANCEL_REASON_MAX_LENGTH), reasonCleared = false) }
    }

    /**
     * CU-10: manda la cancelación (también "Reintentar", que es seguro: cancelar algo cancelado devuelve su estado). El
     * motivo sale del estado antes de mandarlo, salga como salga (DPA-10). Una relectura en curso se cancela: su
     * respuesta, vieja, podría tapar la de la cancelación.
     */
    fun onCancelConfirmed() {
        val state = _uiState.value
        if (!state.canConfirmCancel) return
        val reason = state.reason
        val hadReason = reason.isNotBlank()
        refreshJob?.cancel()
        refreshJob = null
        _uiState.update {
            it.copy(
                reason = "",
                isCancelling = true,
                cancelMessage = null,
                cancelUncertain = false,
                notCancellable = false,
                reasonCleared = false,
                isRefreshing = false,
                stillConfirmed = false,
                refreshMessage = null,
            )
        }
        cancelJob = viewModelScope.launch {
            when (val result = reservationApi.cancel(processId, reason)) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(
                        process = result.value,
                        isCancelling = false,
                        cancelDialogOpen = false,
                        pollProblem = null,
                        remaining = remainingOf(result.value),
                    )
                }
                is ApiResult.Failure -> onCancelFailure(cancelFailure(result.error), hadReason)
            }
            cancelJob = null
        }
    }

    private fun onCancelFailure(failure: CancelFailure, hadReason: Boolean) {
        when (failure.effect) {
            CancelFailureEffect.STAY_IN_DIALOG -> _uiState.update {
                it.copy(
                    isCancelling = false,
                    cancelMessage = failure.message,
                    cancelUncertain = failure.uncertain,
                    reasonCleared = hadReason,
                )
            }
            CancelFailureEffect.REREAD -> {
                _uiState.update {
                    it.copy(
                        isCancelling = false,
                        cancelDialogOpen = false,
                        cancelMessage = failure.message,
                        cancelUncertain = failure.uncertain,
                        notCancellable = failure.notCancellable,
                    )
                }
                refreshOnce()
            }
            CancelFailureEffect.NOT_FOUND -> closeCancel(ProcessStop.NOT_FOUND)
            CancelFailureEffect.SESSION_ENDED -> closeCancel(ProcessStop.SESSION_ENDED)
        }
    }

    private fun closeCancel(stop: ProcessStop) {
        _uiState.update {
            it.copy(
                isCancelling = false,
                isRefreshing = false,
                cancelDialogOpen = false,
                cancelMessage = null,
                cancelUncertain = false,
                notCancellable = false,
                stillConfirmed = false,
                refreshMessage = null,
                stop = it.stop ?: stop,
            )
        }
    }

    /**
     * CU-10: "Volver" cierra el diálogo y descarta el motivo. Con un envío en curso no hace nada: cerrar no lo
     * cortaría, y su resultado se tiene que ver. Si el resultado es incierto, el mensaje queda en la pantalla con
     * "Actualizar".
     */
    fun onCancelDismissed() {
        val state = _uiState.value
        if (!state.cancelDialogOpen || state.isCancelling) return
        _uiState.update {
            it.copy(
                cancelDialogOpen = false,
                reason = "",
                reasonCleared = false,
                cancelMessage = if (it.cancelUncertain) it.cancelMessage else null,
            )
        }
    }

    /**
     * CU-10: "Actualizar" relee el proceso una vez. Lee solo lo local de turnos: si la cancelación llegó a la cátedra,
     * puede tardar en verse (por eso la app no relee sola antes de mostrar "puede que se haya cancelado", DPA-07).
     */
    fun onRefresh() {
        if (!_uiState.value.canRefresh) return
        _uiState.update { it.copy(cancelDialogOpen = false, reason = "", reasonCleared = false) }
        refreshOnce()
    }

    private fun refreshOnce() {
        refreshJob?.cancel()
        _uiState.update { it.copy(isRefreshing = true, refreshMessage = null) }
        refreshJob = viewModelScope.launch {
            when (val result = reservationApi.process(processId)) {
                is ApiResult.Success -> _uiState.update { reread(it, result.value) }
                is ApiResult.Failure -> onRefreshError(result.error)
            }
            refreshJob = null
        }
    }

    /**
     * Lo que deja una relectura de CU-10. Si sigue confirmada después de un resultado incierto, el aviso de
     * [STILL_CONFIRMED_TEXT] reemplaza al mensaje (y "Actualizar" sigue); después de un `409` ([notCancellable]), se
     * agrega "Revisá Mis reservas". Otro estado se muestra tal cual y se va la marca de incierto.
     */
    private fun reread(state: ReservationProcessUiState, process: ReservationProcess): ReservationProcessUiState {
        val confirmed = process.status == ProcessStatus.CONFIRMED
        val message = when {
            state.cancelUncertain -> null
            confirmed && state.notCancellable -> NOT_CANCELLABLE_STILL_CONFIRMED_TEXT
            else -> state.cancelMessage
        }
        return state.copy(
            process = process,
            isRefreshing = false,
            pollProblem = null,
            remaining = remainingOf(process),
            cancelMessage = message,
            cancelUncertain = confirmed && state.cancelUncertain,
            stillConfirmed = confirmed && state.cancelUncertain,
        )
    }

    private fun onRefreshError(error: ApiError) {
        val status = (error as? ApiError.Http)?.status
        when {
            status == 404 && error.code == "RESERVATION_PROCESS_NOT_FOUND" -> closeCancel(ProcessStop.NOT_FOUND)
            status == 401 -> closeCancel(ProcessStop.SESSION_ENDED)
            else -> _uiState.update { it.copy(isRefreshing = false, refreshMessage = commonErrorMessage(error)) }
        }
    }

    private fun startPolling() {
        if (pollJob?.isActive != true) pollJob = viewModelScope.launch { pollLoop() }
    }

    private suspend fun pollLoop() {
        lastAnswerAt?.let { last ->
            val wait = POLL_INTERVAL - (clock.now() - last)
            if (wait > Duration.ZERO) delay(wait)
        }
        while (true) {
            if (cutIfDue()) return
            val result = reservationApi.process(processId)
            lastAnswerAt = clock.now()
            when (result) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(
                        process = result.value,
                        pollProblem = null,
                        remaining = remainingOf(result.value),
                        // El resultado de un envío vale para el estado en que se mandó: si cambió, ya no aplica.
                        phoneMessage = if (result.value.status == it.process?.status) it.phoneMessage else null,
                    )
                }
                is ApiResult.Failure -> onError(result.error)
            }
            if (cutIfDue()) return
            delay(POLL_INTERVAL)
        }
    }

    private suspend fun tickLoop() {
        while (true) {
            _uiState.update { state -> state.copy(remaining = state.process?.let(::remainingOf)) }
            delay(TICK)
        }
    }

    /** 3b y 3c cortan; el resto muestra el aviso de 3a, según el tipo de error, y sigue. */
    private fun onError(error: ApiError) {
        val status = (error as? ApiError.Http)?.status
        when {
            status == 404 && error.code == "RESERVATION_PROCESS_NOT_FOUND" ->
                _uiState.update { it.copy(stop = ProcessStop.NOT_FOUND, pollProblem = null) }
            status == 401 -> _uiState.update { it.copy(stop = ProcessStop.SESSION_ENDED, pollProblem = null) }
            else -> _uiState.update { it.copy(pollProblem = pollProblemOf(error)) }
        }
    }

    /** Aplica [pollDecision]. Si hay que cortar, deja el motivo y para la cuenta regresiva. */
    private fun cutIfDue(): Boolean {
        val state = _uiState.value
        if (state.stop != null) return stopTicking()
        val decision = pollDecision(state.process?.status, state.process?.expiresAt, openedAt, clock.now())
        return when (decision) {
            PollDecision.CONTINUE -> false
            PollDecision.SETTLED -> stopTicking()
            PollDecision.TIMED_OUT -> {
                _uiState.update { it.copy(stop = ProcessStop.TIMED_OUT, pollProblem = null) }
                stopTicking()
            }
        }
    }

    private fun stopTicking(): Boolean {
        tickJob?.cancel()
        tickJob = null
        return true
    }

    private fun remainingOf(process: ReservationProcess): Duration? =
        process.expiresAt?.let { (it - clock.now()).coerceAtLeast(Duration.ZERO) }

    private companion object {
        val TICK = 1.seconds
    }
}
