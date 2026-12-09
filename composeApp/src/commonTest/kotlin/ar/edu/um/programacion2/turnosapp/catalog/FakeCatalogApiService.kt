package ar.edu.um.programacion2.turnosapp.catalog

import ar.edu.um.programacion2.turnosapp.catalog.network.CatalogApiService
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Category
import ar.edu.um.programacion2.turnosapp.catalog.network.model.CategoryList
import ar.edu.um.programacion2.turnosapp.catalog.network.model.CategorySummary
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Professional
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalPage
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalQuery
import ar.edu.um.programacion2.turnosapp.catalog.network.model.SyncStatus
import ar.edu.um.programacion2.turnosapp.core.network.ApiResult
import kotlinx.coroutines.CompletableDeferred

/**
 * Un [CatalogApiService] falso para probar `SearchViewModel` y `AccountViewModel`: devuelve lo que se le indica y anota
 * lo que recibió.
 * Las respuestas de la búsqueda salen de [searchResponses] en orden; si se vacía, [defaultSearchResult].
 */
class FakeCatalogApiService : CatalogApiService {
    var categoriesResult: ApiResult<CategoryList> = ApiResult.Success(CategoryList(catalogVersion = 1, categories = emptyList()))
    var categoriesCalls = 0

    val searchResponses = ArrayDeque<ApiResult<ProfessionalPage>>()
    var defaultSearchResult: ApiResult<ProfessionalPage> = ApiResult.Success(page(version = 1, page = 0, totalPages = 1, ids = 1L..3L))

    /** Cada pedido de búsqueda: los filtros que se mandaron y la página. */
    val searchRequests = mutableListOf<Pair<ProfessionalQuery, Int>>()

    /**
     * Si no es `null`, el próximo pedido de búsqueda espera a que el test la complete: queda en curso. Cada pedido toma
     * la compuerta que había al empezar, así un test puede dejar dos pedidos en curso con compuertas distintas.
     */
    var searchGate: CompletableDeferred<Unit>? = null

    var syncStatusResult: ApiResult<SyncStatus> = ApiResult.Success(SyncStatus())
    var syncStatusCalls = 0

    /** Si no es `null`, `syncStatus()` espera a que el test la complete: el pedido queda en curso. */
    var syncStatusGate: CompletableDeferred<Unit>? = null

    override suspend fun categories(): ApiResult<CategoryList> {
        categoriesCalls++
        return categoriesResult
    }

    override suspend fun searchProfessionals(query: ProfessionalQuery, page: Int, size: Int): ApiResult<ProfessionalPage> {
        searchRequests += query to page
        val gate = searchGate
        searchGate = null
        // La respuesta se elige al empezar, en el orden de los pedidos, no al terminar.
        val result = searchResponses.removeFirstOrNull() ?: defaultSearchResult
        gate?.await()
        return result
    }

    override suspend fun syncStatus(): ApiResult<SyncStatus> {
        syncStatusCalls++
        syncStatusGate?.await()
        return syncStatusResult
    }
}

fun professional(id: Long, enabled: Boolean = true) = Professional(
    id = id,
    firstName = "Nombre$id",
    lastName = "Apellido$id",
    enabled = enabled,
    category = CategorySummary(id = 1, name = "Cardiología", enabled = true),
)

fun page(version: Long, page: Int, totalPages: Int, ids: LongRange) = ProfessionalPage(
    catalogVersion = version,
    page = page,
    size = 20,
    totalElements = ids.count().toLong(),
    totalPages = totalPages,
    professionals = ids.map { professional(it) },
)

fun category(id: Long, name: String, enabled: Boolean = true) = Category(id = id, name = name, enabled = enabled)
