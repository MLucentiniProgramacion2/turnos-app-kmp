@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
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

/** Lo que dibuja la pantalla del proceso (CU-07 y CU-08). */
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
    val canLeave: Boolean get() = !isSubmittingPhone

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

    // El teléfono es un dato personal (DPA-10): no va a ningún toString().
    override fun toString(): String =
        "ReservationProcessUiState(process=$process, pollProblem=$pollProblem, remaining=$remaining, stop=$stop, " +
            "phone=***, isSubmittingPhone=$isSubmittingPhone, phoneMessage=$phoneMessage, " +
            "phoneDeadlinePassed=$phoneDeadlinePassed)"
}

/**
 * Seguir el proceso de reserva (CU-07, DPA-08) e informar el teléfono (CU-08). Consulta cada 2 s solo mientras la
 * pantalla se ve ([onVisible] y [onHidden]) y corta en `CONFIRMED` o un estado final, en `expiresAt` + 1 minuto o a los
 * 12 minutos sin `expiresAt` ([pollDecision]). Un error no corta. La cuenta regresiva se recalcula cada segundo con el
 * [clock]; no se descuenta. Mientras se envía el teléfono, la consulta se pausa.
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
