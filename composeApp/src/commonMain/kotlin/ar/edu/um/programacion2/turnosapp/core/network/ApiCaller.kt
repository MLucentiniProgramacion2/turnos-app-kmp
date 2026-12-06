package ar.edu.um.programacion2.turnosapp.core.network

import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.json.JsonObject

/**
 * Arma el [ApiResult] de cada pedido, para que ningún `ApiService` le tire una excepción al ViewModel (DPA-04). También
 * es el lugar que detecta el 401 de un pedido autenticado y cierra la sesión (CU-03).
 */
class ApiCaller(
    private val logger: AppLogger,
    private val sessionStore: SessionStore,
) {
    /**
     * Corre [request] y, si la respuesta es 2xx, la lee con [read]. Nunca tira una excepción, salvo
     * `CancellationException`, que se relanza: es la forma en que una corrutina se entera de que la cancelaron (por
     * ejemplo, porque se cerró la pantalla) y tragarla la dejaría corriendo.
     */
    suspend fun <T> safeCall(
        service: Service,
        request: suspend () -> HttpResponse,
        read: suspend (HttpResponse) -> T,
    ): ApiResult<T> {
        val response = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ApiResult.Failure(failureWithoutResponse(service, e))
        }

        if (!response.status.isSuccess()) {
            val error = httpError(service, response)
            if (error.status == 401) onUnauthorized(response)
            return ApiResult.Failure(error)
        }

        return try {
            ApiResult.Success(read(response))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.log("[${service.displayName}] respuesta ${response.status.value} ilegible: ${e::class.simpleName}")
            ApiResult.Failure(ApiError.Unreadable(service))
        }
    }

    /**
     * Una falla sin respuesta HTTP. El `catch` de [safeCall] es amplio (`Exception`, no solo `IOException`) porque no
     * todas las fallas de red son `IOException`: CIO tira `java.nio.channels.UnresolvedAddressException` (una
     * `IllegalArgumentException`) cuando no resuelve un nombre. Se separan tres casos:
     * - la conexión no se abrió ([isConnectFailure], o el plazo de conexión de Ktor): el pedido no llegó;
     * - otra `IOException` (incluye el plazo del pedido de Ktor, `HttpRequestTimeoutException`): puede haber llegado;
     * - cualquier otra excepción: también "puede haber llegado", que es lo prudente en una operación con efectos
     *   (DPA-07), pero probablemente sea un error nuestro (por ejemplo, un DTO sin `@Serializable`, que falla antes de
     *   mandar nada). El log lo dice, con el nombre completo de la clase y nunca el mensaje, que puede repetir datos
     *   del pedido.
     */
    private fun failureWithoutResponse(service: Service, e: Exception): ApiError {
        val prefix = "[${service.displayName}]"
        return when {
            e is ConnectTimeoutException || e.isConnectFailure() -> {
                logger.log("$prefix CouldNotConnect: ${e::class.simpleName}")
                ApiError.CouldNotConnect(service)
            }
            e is IOException -> {
                logger.log("$prefix NoResponse: ${e::class.simpleName}")
                ApiError.NoResponse(service)
            }
            else -> {
                logger.log("$prefix NoResponse por un error inesperado (posible bug): ${e::class.qualifiedName}")
                ApiError.NoResponse(service)
            }
        }
    }

    /**
     * Un 401 de un pedido autenticado (sin la marca `PublicRequest`) significa que el token venció o no sirve: cierra la
     * sesión con el aviso (CU-03), en cualquiera de los dos servicios. El 401 de un pedido público, como el login, es
     * "usuario o contraseña incorrectos" (CU-02) y no toca la sesión.
     */
    private fun onUnauthorized(response: HttpResponse) {
        val request = response.call.request
        if (request.attributes.isPublicRequest()) return
        val sentToken = bearerTokenOf(request.headers[HttpHeaders.Authorization]) ?: return
        sessionStore.expire(sentToken)
    }

    /**
     * Un 4xx o 5xx. El cuerpo se lee como `JsonObject`, tolerando que no venga o no sea JSON. Al log van solo el
     * status, el `code` y el `detail` (los servicios garantizan que el `detail` no repite lo que mandó el cliente).
     */
    private suspend fun httpError(service: Service, response: HttpResponse): ApiError.Http {
        val body = readJsonObject(response)
        val error = ApiError.Http(
            service = service,
            status = response.status.value,
            body = body,
            retryAfterSeconds = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull(),
        )
        logger.log("[${service.displayName}] HTTP ${error.status} code=${error.code} detail=${error.stringProperty("detail")}")
        return error
    }

    private suspend fun readJsonObject(response: HttpResponse): JsonObject? = try {
        val text = response.bodyAsText()
        if (text.isBlank()) null else AppJson.parseToJsonElement(text) as? JsonObject
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
