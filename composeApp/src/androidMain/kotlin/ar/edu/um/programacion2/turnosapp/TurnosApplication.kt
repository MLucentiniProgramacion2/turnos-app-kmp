package ar.edu.um.programacion2.turnosapp

import android.app.Application
import ar.edu.um.programacion2.turnosapp.core.config.ApiConfig

/**
 * Android crea una sola por proceso, antes que cualquier Activity. Guarda el [AppContainer] (y con él la sesión en
 * memoria), que tiene que sobrevivir a que se destruya la Activity. Las URL base salen de la opción de build
 * `turnosapp.target` (DPA-11), por `BuildConfig`.
 */
class TurnosApplication : Application() {
    val container: AppContainer by lazy {
        AppContainer(
            ApiConfig(
                turnosBaseUrl = BuildConfig.TURNOS_BASE_URL,
                catalogoBaseUrl = BuildConfig.CATALOGO_BASE_URL,
            ),
        )
    }
}
