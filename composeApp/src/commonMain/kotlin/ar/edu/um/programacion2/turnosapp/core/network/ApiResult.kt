package ar.edu.um.programacion2.turnosapp.core.network

/** Lo que devuelve todo pedido de un `ApiService`: el valor o el error. Nunca una excepción (salvo la cancelación). */
sealed interface ApiResult<out T> {
    data class Success<out T>(val value: T) : ApiResult<T>
    data class Failure(val error: ApiError) : ApiResult<Nothing>
}
