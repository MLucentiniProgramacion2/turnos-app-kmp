@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.reservation.ui

import ar.edu.um.programacion2.turnosapp.reservation.network.model.ProcessStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Cada cuánto se consulta el proceso con la pantalla visible (DPT-04 de turnos, DPA-08). */
val POLL_INTERVAL: Duration = 2.seconds

/** Cuánto después de `expiresAt` se deja de consultar un proceso que sigue intermedio (CU-07 3d). */
val EXPIRY_MARGIN: Duration = 1.minutes

/** Sin `expiresAt`, cuánto después de abrir la pantalla se deja de consultar (CU-07 3e: un hold dura 10 minutos). */
val NO_EXPIRY_LIMIT: Duration = 12.minutes

/** Qué hacer con la consulta periódica. */
enum class PollDecision {
    /** Seguir consultando. */
    CONTINUE,

    /** El proceso llegó a `CONFIRMED` o a un estado final: no hay nada más que esperar. */
    SETTLED,

    /** Pasó el plazo con el proceso intermedio o desconocido (3d, 3e): se deriva a Mis reservas. */
    TIMED_OUT,
}

/**
 * ¿Sigo consultando? (DPA-08). [status] es el del último proceso leído, o `null` si todavía no se pudo leer. Los dos
 * cortes por tiempo son **estrictos** (`now > límite`): en el instante exacto se sigue consultando, como la
 * reconciliación de turnos (`ReconciliationPolicy`: `now.isAfter(expiresAt.plus(expiryMargin))`). Un estado
 * desconocido es intermedio (3h). [openedAt] es cuándo se creó el ViewModel, no cuándo volvió a verse la pantalla.
 */
fun pollDecision(status: ProcessStatus?, expiresAt: Instant?, openedAt: Instant, now: Instant): PollDecision {
    if (status != null && status.isSettled) return PollDecision.SETTLED
    val limit = if (expiresAt != null) expiresAt + EXPIRY_MARGIN else openedAt + NO_EXPIRY_LIMIT
    return if (now > limit) PollDecision.TIMED_OUT else PollDecision.CONTINUE
}
