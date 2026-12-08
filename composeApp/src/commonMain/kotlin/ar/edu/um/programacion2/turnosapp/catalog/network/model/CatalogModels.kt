package ar.edu.um.programacion2.turnosapp.catalog.network.model

import kotlinx.serialization.Serializable

/**
 * Respuesta de `GET /api/categories` (`CategoryListResponse` del catálogo, CU-06): las categorías y la versión del
 * catálogo de la que salen. El catálogo las da ordenadas por `id`; la app las ordena por nombre para mostrarlas.
 */
@Serializable
data class CategoryList(
    val catalogVersion: Long,
    val categories: List<Category>,
)

/**
 * Una categoría (`CategoryResponse` del catálogo). No declara `description`: la app no la muestra, y el `Json` ignora
 * las claves que el DTO no tiene.
 */
@Serializable
data class Category(
    val id: Long,
    val name: String,
    val enabled: Boolean,
)

/**
 * Respuesta de `GET /api/professionals` (`ProfessionalPageResponse` del catálogo, CU-05): una página y la versión del
 * catálogo con la que se resolvió. La página, los totales y la versión salen de la misma transacción, así que comparar
 * [catalogVersion] entre páginas alcanza para saber si son de la misma versión (CU-04, 7b).
 */
@Serializable
data class ProfessionalPage(
    val catalogVersion: Long,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val professionals: List<Professional>,
)

/** Un profesional de la búsqueda (`ProfessionalResponse` del catálogo). */
@Serializable
data class Professional(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val enabled: Boolean,
    val category: CategorySummary,
)

/**
 * La categoría de un profesional (`CategorySummaryResponse` del catálogo). Trae [enabled] porque un profesional
 * habilitado puede estar en una categoría deshabilitada: aparece igual y se puede reservar (CU-05 del catálogo).
 */
@Serializable
data class CategorySummary(
    val id: Long,
    val name: String,
    val enabled: Boolean,
)

/**
 * El día de la semana del filtro de disponibilidad. Se manda con su [name] (`MONDAY` a `SUNDAY`, en mayúsculas, como
 * pide el catálogo). No tiene `UNKNOWN`: la app lo manda y nunca lo recibe, así que no hay un valor desconocido que
 * tolerar. [label] es cómo se lee en "Atiende los ...".
 */
enum class Weekday(val label: String) {
    MONDAY("lunes"),
    TUESDAY("martes"),
    WEDNESDAY("miércoles"),
    THURSDAY("jueves"),
    FRIDAY("viernes"),
    SATURDAY("sábados"),
    SUNDAY("domingos"),
}

/**
 * Los filtros de `GET /api/professionals` tal como se mandan: `null` es "no se manda". Lo arma `SearchFilters.toQuery()`,
 * que ya recortó el nombre y tradujo el estado. [from] y [to] van como `HH:mm`, y se puede mandar uno solo.
 */
data class ProfessionalQuery(
    val categoryId: Long? = null,
    val name: String? = null,
    val enabled: Boolean? = null,
    val day: Weekday? = null,
    val from: String? = null,
    val to: String? = null,
)
