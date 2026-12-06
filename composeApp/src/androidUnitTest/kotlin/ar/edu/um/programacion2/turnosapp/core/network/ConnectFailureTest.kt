package ar.edu.um.programacion2.turnosapp.core.network

import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.request.get
import kotlinx.coroutines.test.runTest
import java.net.ConnectException
import java.net.SocketException
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * En androidUnitTest y no en commonTest porque usa las clases de `java.net` que tira CIO en Android (medición 5 del
 * issue #5). Corre igual con `testDebugUnitTest`.
 */
class ConnectFailureTest {

    private val caller = ApiCaller(logger = {}, sessionStore = SessionStore())

    private suspend fun callThrowing(exception: Exception): ApiResult<Unit> {
        val client = createHttpClient(MockEngine { throw exception })
        return caller.safeCall(Service.CATALOGO, request = { client.get("http://10.0.2.2:8081/api/x") }, read = {})
    }

    @Test
    fun aRefusedConnectionIsCouldNotConnect() = runTest {
        val result = callThrowing(ConnectException("Connection refused"))

        assertEquals(ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO)), result)
    }

    @Test
    fun aConnectionResetMayHaveArrivedSoItIsNoResponse() = runTest {
        val result = callThrowing(SocketException("Connection reset"))

        assertEquals(ApiResult.Failure(ApiError.NoResponse(Service.CATALOGO)), result)
    }

    @Test
    fun anUnresolvedNameIsCouldNotConnectAlthoughItIsNotAnIoException() = runTest {
        // CIO la tira cuando no resuelve un nombre; es una IllegalArgumentException, no una IOException.
        val result = callThrowing(java.nio.channels.UnresolvedAddressException())

        assertEquals(ApiResult.Failure(ApiError.CouldNotConnect(Service.CATALOGO)), result)
    }

    @Test
    fun whatCountsAsAConnectFailureOnAndroid() {
        val cases = listOf(
            ConnectException("Connection refused") to true,
            ConnectTimeoutException("Connect timeout has expired", null) to true,
            java.net.NoRouteToHostException() to true,
            java.net.UnknownHostException("turnos") to true,
            java.nio.channels.UnresolvedAddressException() to true,
            SocketException("Connection reset") to false,
            java.io.IOException("Broken pipe") to false,
        )
        for ((exception, expected) in cases) {
            assertEquals(expected, exception.isConnectFailure(), exception.toString())
        }
    }
}
