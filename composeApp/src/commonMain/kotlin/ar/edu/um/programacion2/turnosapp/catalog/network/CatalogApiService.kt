package ar.edu.um.programacion2.turnosapp.catalog.network

import ar.edu.um.programacion2.turnosapp.catalog.network.model.CategoryList
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalPage
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalQuery
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncStatus
import ar.edu.um.programacion2.turnosapp.core.network.ApiCaller
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import ar.edu.um.programacion2.turnosapp.core.network.Service
import ar.edu.um.programacion2.turnosapp.core.network.Timeouts
import ar.edu.um.programacion2.turnosapp.core.network.requestTimeout
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter

/**
 * El servicio de catálogo: búsqueda de profesionales y categorías (CU-04; CU-05 y CU-06 del catálogo) y estado de la
 * sincronización (CU-11; CU-09 del catálogo).
 */
interface CatalogApiService {
    /** `GET /api/categories`, sin `enabled`: todas, también las deshabilitadas. */
    suspend fun categories(): ApiResult<CategoryList>

    /** `GET /api/professionals` con los filtros no nulos de [query], [page] (desde 0) y [size]. */
    suspend fun searchProfessionals(query: ProfessionalQuery, page: Int, size: Int = PAGE_SIZE): ApiResult<ProfessionalPage>

    /** `GET /api/sync/status`: la versión local, la publicada, si hay una sincronización en curso y el último error. */
    suspend fun syncStatus(): ApiResult<SyncStatus>

    companion object {
        /** De a 20, como el valor por defecto del catálogo (DPA-14). */
        const val PAGE_SIZE = 20
    }
}

/**
 * Los tres pedidos son autenticados: no llevan la marca `publicRequest()`, así que el token lo agrega `BearerAuth` y un
 * 401 cierra la sesión (lo hace `ApiCaller`).
 */
class KtorCatalogApiService(
    private val client: HttpClient,
    private val caller: ApiCaller,
    private val baseUrl: String,
) : CatalogApiService {

    override suspend fun categories(): ApiResult<CategoryList> = caller.safeCall(
        service = Service.CATALOGO,
        request = {
            client.get("$baseUrl/api/categories") {
                requestTimeout(Timeouts.CATALOG)
            }
        },
        read = { it.body<CategoryList>() },
    )

    override suspend fun searchProfessionals(
        query: ProfessionalQuery,
        page: Int,
        size: Int,
    ): ApiResult<ProfessionalPage> = caller.safeCall(
        service = Service.CATALOGO,
        request = {
            client.get("$baseUrl/api/professionals") {
                requestTimeout(Timeouts.CATALOG)
                // `parameter` no agrega la clave si el valor es null: un filtro ausente no se manda.
                parameter("categoryId", query.categoryId)
                parameter("name", query.name)
                parameter("enabled", query.enabled)
                parameter("day", query.day?.name)
                parameter("from", query.from)
                parameter("to", query.to)
                parameter("page", page)
                parameter("size", size)
            }
        },
        read = { it.body<ProfessionalPage>() },
    )

    override suspend fun syncStatus(): ApiResult<SyncStatus> = caller.safeCall(
        service = Service.CATALOGO,
        request = {
            client.get("$baseUrl/api/sync/status") {
                requestTimeout(Timeouts.CATALOG)
            }
        },
        read = { it.body<SyncStatus>() },
    )
}
