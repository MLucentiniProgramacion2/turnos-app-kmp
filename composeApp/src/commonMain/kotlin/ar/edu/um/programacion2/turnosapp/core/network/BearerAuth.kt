package ar.edu.um.programacion2.turnosapp.core.network

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.HttpHeaders
import io.ktor.util.AttributeKey
import io.ktor.util.Attributes

/**
 * La marca de un pedido público (`POST /api/register` y `POST /api/authenticate`). Es un atributo del pedido: viaja con
 * él dentro de Ktor, pero nunca sale a la red. Todo pedido sin la marca es autenticado, así que olvidarse de ponerla
 * no deja un pedido protegido sin token.
 */
private val PublicRequestKey = AttributeKey<Unit>("PublicRequest")

/** Marca este pedido como público: no lleva token, y su 401 no cierra la sesión. */
fun HttpRequestBuilder.publicRequest() {
    attributes.put(PublicRequestKey, Unit)
}

/** Si el pedido se marcó con [publicRequest]. */
internal fun Attributes.isPublicRequest(): Boolean = contains(PublicRequestKey)

/**
 * El único lugar que agrega `Authorization: Bearer` (CU-02): a todo pedido sin la marca [publicRequest], si hay
 * sesión. El token se lee en el momento de cada pedido.
 */
internal fun bearerAuthPlugin(tokenProvider: () -> String?) = createClientPlugin("BearerAuth") {
    onRequest { request, _ ->
        if (request.attributes.isPublicRequest()) return@onRequest
        val token = tokenProvider() ?: return@onRequest
        request.headers[HttpHeaders.Authorization] = "Bearer $token"
    }
}

/** El token que llevaba un pedido, o `null` si salió sin él. */
internal fun bearerTokenOf(authorizationHeader: String?): String? =
    authorizationHeader?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")
