package ar.edu.um.programacion2.turnosapp.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * El `Json` de la app. `ignoreUnknownKeys`, como el repo de referencia: una clave que el DTO no declara no rompe la
 * lectura. `coerceInputValues`: un valor de enum que la app no conoce cae en el valor por defecto del DTO (`UNKNOWN`).
 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/**
 * El `HttpClient` compartido por los dos servicios. El motor se recibe por parámetro: CIO en la app y `MockEngine` en
 * los tests. Sin el plugin `Logging` (DPA-10). `expectSuccess = false`: un 4xx o 5xx no es una excepción, lo lee
 * [ApiCaller.safeCall]. [tokenProvider] da el token de la sesión para el único lugar que lo agrega ([bearerAuthPlugin]).
 */
fun createHttpClient(engine: HttpClientEngine, tokenProvider: () -> String? = { null }): HttpClient = HttpClient(engine) {
    expectSuccess = false
    install(bearerAuthPlugin(tokenProvider))
    install(ContentNegotiation) {
        json(AppJson)
    }
    install(HttpTimeout) {
        connectTimeoutMillis = Timeouts.CONNECT.inWholeMilliseconds
        requestTimeoutMillis = Timeouts.DEFAULT_REQUEST.inWholeMilliseconds
    }
}
