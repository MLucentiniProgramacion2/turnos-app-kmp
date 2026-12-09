package ar.edu.um.programacion2.turnosapp.core.network

import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Los plazos de la app, en un solo lugar (DPA-05). Cada uno es mayor que el peor caso del backend para esa operación:
 * si la app cortara antes, diría "falló" mientras el servidor todavía lo está haciendo. Los de las otras operaciones
 * se suman con su caso de uso.
 */
object Timeouts {
    /** Para conectar, en cualquier pedido. Una conexión rechazada falla al instante; esto pesa si el host no responde. */
    val CONNECT: Duration = 5.seconds

    /** Para un pedido sin plazo propio, así ninguno espera para siempre. Cada operación lo pisa con el suyo. */
    val DEFAULT_REQUEST: Duration = 10.seconds

    /** Registro, login y cuenta: son locales de turnos. */
    val AUTH: Duration = 10.seconds

    /**
     * Búsqueda de profesionales, categorías y estado de la sincronización: son locales del catálogo (CU-04, CU-11; el
     * estado es una fila de su base, sin llamar a la cátedra).
     */
    val CATALOG: Duration = 10.seconds

    /**
     * Disponibilidad (CU-05). Peor caso en turnos: el catálogo (2 s de conexión + 5 s de respuesta) más las ocupaciones
     * de la cátedra (2 s + 5 s), unos 14 s (`application.yml` de turnos: `catalogo.api.*` y `catedra.api.*`).
     */
    val AVAILABILITY: Duration = 20.seconds

    /**
     * Reservar (CU-06). Peor caso en turnos: el catálogo (2 s + 5 s), crear el hold en la cátedra (2 s + 5 s) y
     * confirmarlo (2 s + 5 s), unos 21 s (`catalogo.api.*` y `catedra.api.*` de su `application.yml`). Con efectos: sin
     * respuesta a tiempo es "no sabemos" (DPA-07).
     */
    val START_RESERVATION: Duration = 30.seconds

    /**
     * El estado de un proceso (CU-07), cada 2 s. Turnos lee solo lo guardado, sin llamar al catálogo ni a la cátedra:
     * responde en milisegundos. Un plazo corto hace que una consulta colgada no atrase a la siguiente.
     */
    val PROCESS: Duration = 5.seconds

    /**
     * Enviar el teléfono (CU-08). Peor caso en turnos: comprobar el topic de la cátedra (5 s) y esperar la confirmación
     * del envío (8 s, más que `max.block.ms` + `delivery.timeout.ms`), unos 13 s (`CatedraKafkaProperties` de turnos).
     * Con efectos: sin respuesta a tiempo es "no sabemos" (DPA-07).
     */
    val PHONE: Duration = 20.seconds

    /**
     * Mis reservas (CU-09). Turnos lee la página local y, si algún proceso puede cambiar, hace **una** consulta al
     * listado de la cátedra por página, con un plazo total de 10 s (`catedra.api.list-deadline`, `CatedraApiProperties`
     * de turnos): no empieza una página de la cátedra si no le quedan 2 s de conexión + 5 s de respuesta. Más las
     * lecturas y escrituras locales de la convergencia. No tiene efectos para la app: sin respuesta es solo un error.
     */
    val MY_RESERVATIONS: Duration = 20.seconds

    /**
     * Cancelar una reserva (CU-10). Peor caso en turnos: una llamada a la cátedra, 2 s de conexión y 5 s de respuesta
     * (DPT-13), unos 7 s, más lo local. Con efectos: sin respuesta a tiempo es "no sabemos" (DPA-07).
     */
    val CANCEL: Duration = 15.seconds
}

/** Pisa el plazo total del pedido (incluye conectar) con el de la operación. */
fun HttpRequestBuilder.requestTimeout(duration: Duration) {
    timeout { requestTimeoutMillis = duration.inWholeMilliseconds }
}
