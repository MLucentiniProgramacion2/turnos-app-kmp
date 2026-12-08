@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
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

    /** 3b: `404 RESERVATION_PROCESS_NOT_FOUND`. */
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

/** Lo que dibuja la pantalla del proceso (CU-07). */
data class ReservationProcessUiState(
    /** El último proceso leído, o `null` si todavía no se pudo leer. */
    val process: ReservationProcess? = null,
    /** 3a: la última consulta falló, y por qué. Se sigue consultando y el aviso se va con la primera que responde. */
    val pollProblem: PollProblem? = null,
    /** Lo que falta hasta `expiresAt`, nunca negativo; `null` si el proceso no tiene `expiresAt`. */
    val remaining: Duration? = null,
    val stop: ProcessStop? = null,
) {
    /** La cuenta regresiva a la vista: hay `expiresAt`, el proceso sigue intermedio y no se cortó. */
    val showCountdown: Boolean
        get() = remaining != null && process?.status?.isSettled == false && stop == null

    /** 3f: la cuenta llegó a cero con el proceso intermedio. */
    val countdownOver: Boolean get() = showCountdown && remaining == Duration.ZERO
}

/**
 * Seguir el proceso de reserva (CU-07, DPA-08). Consulta cada 2 s solo mientras la pantalla se ve ([onVisible] y
 * [onHidden]) y corta en `CONFIRMED` o un estado final, en `expiresAt` + 1 minuto o a los 12 minutos sin `expiresAt`
 * ([pollDecision]). Un error no corta. La cuenta regresiva se recalcula cada segundo con el [clock]; no se descuenta.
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

    /** Cuándo respondió (bien o mal) la última consulta, para no repetirla antes de tiempo al volver a verse. */
    private var lastAnswerAt: Instant? = null

    /** Ya no hay nada que consultar: el proceso se asentó o se cortó. */
    private val finished: Boolean
        get() = _uiState.value.stop != null || _uiState.value.process?.status?.isSettled == true

    /**
     * La pantalla empezó a verse (3g). Si no había cortado, consulta y sigue cada 2 s, y arranca la cuenta regresiva.
     * Consulta en el momento, salvo que la última respuesta sea de hace menos de 2 s (por ejemplo, al rotar): ahí
     * espera lo que falta, así rotar no agrega consultas.
     */
    fun onVisible() {
        if (finished) return
        if (pollJob?.isActive != true) pollJob = viewModelScope.launch { pollLoop() }
        if (tickJob?.isActive != true) tickJob = viewModelScope.launch { tickLoop() }
    }

    /** La pantalla dejó de verse (otra encima, la app en segundo plano o rotando): se pausa todo. */
    fun onHidden() {
        pollJob?.cancel()
        pollJob = null
        tickJob?.cancel()
        tickJob = null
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
                    it.copy(process = result.value, pollProblem = null, remaining = remainingOf(result.value))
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
