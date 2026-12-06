package ar.edu.um.programacion2.turnosapp.core.network

/**
 * Si la excepción dice que la conexión no se pudo abrir (el pedido no llegó). Es `expect`/`actual` porque, con CIO en
 * Android, una conexión rechazada llega como `java.net.ConnectException` (medido en el issue #5), y `commonMain` no
 * puede usar clases de `java.net`. La versión de Android está en `androidMain`.
 */
expect fun Throwable.isConnectFailure(): Boolean
