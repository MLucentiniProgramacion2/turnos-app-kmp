@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp.core.time

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Un reloj que marca lo que el test le pone en [now]. */
class FakeClock(var now: Instant) : Clock {
    override fun now(): Instant = now
}
