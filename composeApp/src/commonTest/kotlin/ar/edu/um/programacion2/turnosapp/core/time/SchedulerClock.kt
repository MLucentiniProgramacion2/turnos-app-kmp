@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package ar.edu.um.programacion2.turnosapp.core.time

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Un reloj que avanza con el tiempo virtual de `runTest`: "ahora" es [start] más lo que avanzó el [scheduler]. Así un
 * `delay` y el reloj del ViewModel van juntos, y los cortes por tiempo se prueban sin esperar de verdad.
 */
class SchedulerClock(private val scheduler: TestCoroutineScheduler, private val start: Instant) : Clock {
    override fun now(): Instant = start + scheduler.currentTime.milliseconds
}
