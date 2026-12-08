@file:OptIn(ExperimentalTime::class)

package ar.edu.um.programacion2.turnosapp

import androidx.compose.runtime.staticCompositionLocalOf
import ar.edu.um.programacion2.turnosapp.auth.network.AuthApiService
import ar.edu.um.programacion2.turnosapp.auth.network.KtorAuthApiService
import ar.edu.um.programacion2.turnosapp.catalog.network.CatalogApiService
import ar.edu.um.programacion2.turnosapp.catalog.network.KtorCatalogApiService
import ar.edu.um.programacion2.turnosapp.core.config.ApiConfig
import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.AppLogger
import ar.edu.um.programacion2.turnosapp.core.network.ConsoleLogger
import ar.edu.um.programacion2.turnosapp.core.network.createHttpClient
import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import ar.edu.um.programacion2.turnosapp.main.MainTabRequests
import ar.edu.um.programacion2.turnosapp.reservation.network.KtorReservationApiService
import ar.edu.um.programacion2.turnosapp.reservation.network.ReservationApiService
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Las dependencias de la app, armadas a mano una sola vez (DPA-01, sin Koin). Lo crea `TurnosApplication`, que vive
 * mientras vive el proceso: así la sesión en memoria sobrevive a que Android destruya y recree la Activity (al rotar o
 * con "No conservar actividades"). Cada ViewModel recibe por constructor lo que usa de acá.
 */
class AppContainer(
    config: ApiConfig,
    engine: HttpClientEngine = CIO.create(),
    logger: AppLogger = ConsoleLogger,
) {
    /**
     * El reloj de los ViewModels que calculan fechas o plazos ("hoy" en Mendoza, la cuenta regresiva). Va en el cuerpo y
     * no en el constructor: `Clock` es experimental en Kotlin 2.2.20, y como parámetro el `@OptIn` se contagiaría a todo
     * el que construye el contenedor. Los tests le pasan un reloj falso directo al ViewModel.
     */
    val clock: Clock = Clock.System

    val sessionStore: SessionStore = SessionStore()

    /** Los pedidos de pestaña desde una pantalla de detalle ("Ver mis reservas"), atados a la sesión en que se hicieron. */
    val mainTabRequests: MainTabRequests = MainTabRequests(sessionStore)

    private val httpClient: HttpClient = createHttpClient(engine, tokenProvider = { sessionStore.token })

    private val apiCaller: ApiCaller = ApiCaller(logger, sessionStore)

    val authApi: AuthApiService = KtorAuthApiService(httpClient, apiCaller, config.turnosBaseUrl)

    val catalogApi: CatalogApiService = KtorCatalogApiService(httpClient, apiCaller, config.catalogoBaseUrl)

    val reservationApi: ReservationApiService = KtorReservationApiService(httpClient, apiCaller, config.turnosBaseUrl)
}

/**
 * Cómo llega el [AppContainer] a cada pantalla: `App` lo provee y cada `Screen` lo lee para crear su ViewModel. No va
 * como campo de la `Screen`, porque Voyager guarda las pantallas para restaurarlas y el contenedor no se puede guardar.
 */
val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("Falta el AppContainer: App lo provee con CompositionLocalProvider")
}
