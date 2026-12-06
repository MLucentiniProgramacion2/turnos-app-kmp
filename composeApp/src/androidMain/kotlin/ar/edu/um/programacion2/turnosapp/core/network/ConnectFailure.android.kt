package ar.edu.um.programacion2.turnosapp.core.network

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

/**
 * En Android (CIO), lo que significa "no se pudo abrir la conexión": rechazada (`ConnectException`; también el plazo de
 * conexión de Ktor, `ConnectTimeoutException`, que hereda de ella), sin ruta al host o un nombre que no se resuelve.
 * Una `SocketException` como "Connection reset" no está: puede pasar después de mandar el pedido.
 */
actual fun Throwable.isConnectFailure(): Boolean =
    this is ConnectException ||
        this is NoRouteToHostException ||
        this is UnknownHostException ||
        this is UnresolvedAddressException
