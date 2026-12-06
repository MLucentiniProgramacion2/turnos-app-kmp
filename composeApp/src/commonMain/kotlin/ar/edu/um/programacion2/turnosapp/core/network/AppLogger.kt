package ar.edu.um.programacion2.turnosapp.core.network

/**
 * El log de diagnóstico de la red. Solo recibe lo que arma [ApiCaller.safeCall] (servicio, status, `code`, `detail` y
 * el tipo de la excepción): nunca el cuerpo, los headers, el token ni lo que escribió el usuario (DPA-10).
 */
fun interface AppLogger {
    fun log(message: String)
}

/** En Android, `println` va al logcat (etiqueta `System.out`). */
val ConsoleLogger: AppLogger = AppLogger { message -> println("turnosapp: $message") }
