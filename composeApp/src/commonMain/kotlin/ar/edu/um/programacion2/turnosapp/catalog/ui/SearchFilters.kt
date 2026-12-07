package ar.edu.um.programacion2.turnosapp.catalog.ui

import ar.edu.um.programacion2.turnosapp.catalog.network.model.Category
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalQuery
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Weekday
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.ui.commonErrorMessage

/** "Habilitados" (sin parámetro: el catálogo toma `true`) o "Deshabilitados" (`enabled=false`). */
enum class StatusFilter { ENABLED, DISABLED }

/**
 * Los filtros como los ve y los edita el usuario, sin normalizar (CU-04, paso 4). [toQuery] los traduce a lo que se
 * manda. [from] y [to] son `HH:mm` o `null` ("Cualquier hora").
 */
data class SearchFilters(
    val categoryId: Long? = null,
    val name: String = "",
    val status: StatusFilter = StatusFilter.ENABLED,
    val day: Weekday? = null,
    val from: String? = null,
    val to: String? = null,
)

/**
 * Largo máximo del nombre, el mismo que `ProfessionalSearchParams.NAME_MAX_LENGTH` del catálogo (`@Size(max = 100)`).
 */
const val NAME_MAX_LENGTH = 100

/**
 * El nombre recortado a [NAME_MAX_LENGTH]. `String.length` cuenta unidades UTF-16, igual que `@Size` de Java en el
 * catálogo: los 100 de la app y los del catálogo son la misma medida. Un emoji ocupa dos unidades (un par de
 * surrogates); si el corte cae entre las dos, se corta una antes para no dejar medio carácter al final.
 */
fun limitName(text: String): String {
    if (text.length <= NAME_MAX_LENGTH) return text
    val end = if (text[NAME_MAX_LENGTH - 1].isHighSurrogate()) NAME_MAX_LENGTH - 1 else NAME_MAX_LENGTH
    return text.substring(0, end)
}

/**
 * Lo que se manda al catálogo (contrato de CU-05 del catálogo): el nombre sin los espacios de los extremos y, si queda
 * vacío, ausente; "Habilitados" sin parámetro; [SearchFilters.from] y [SearchFilters.to] tal cual, aunque venga uno
 * solo (la franja queda abierta del otro lado).
 */
fun SearchFilters.toQuery(): ProfessionalQuery = ProfessionalQuery(
    categoryId = categoryId,
    name = name.trim().ifEmpty { null },
    enabled = when (status) {
        StatusFilter.ENABLED -> null
        StatusFilter.DISABLED -> false
    },
    day = day,
    from = from,
    to = to,
)

/**
 * CU-04, 5a: las dos reglas combinadas del catálogo (`timeRangeHasDay` y `timeRangeOrdered`). `null` si la franja es
 * válida. Con los menús, una franja sin día no se puede armar (se deshabilitan sin día), pero la regla queda acá igual.
 * Las horas son `HH:mm` con dos dígitos, así que comparar los textos es comparar las horas.
 */
fun validateTimeRange(day: Weekday?, from: String?, to: String?): String? = when {
    day == null && (from != null || to != null) -> "Elegí un día para usar la franja"
    from != null && to != null && from >= to -> "\"Desde\" tiene que ser anterior a \"hasta\""
    else -> null
}

/** Las horas de "desde": de 00:00 a 23:30, cada media hora (48). */
fun fromOptions(): List<String> = halfHours()

/**
 * Las horas de "hasta": de 00:30 a 23:30 (47). Sin 00:00, porque la franja es semiabierta `[desde, hasta)` y
 * `[desde, 00:00)` nunca es válida. "Cualquier hora" (sin `to`) es hasta el final del día.
 */
fun toOptions(): List<String> = halfHours().drop(1)

private fun halfHours(): List<String> = (0 until 48).map { i ->
    val hour = (i / 2).toString().padStart(2, '0')
    val minute = if (i % 2 == 0) "00" else "30"
    "$hour:$minute"
}

/**
 * Las categorías ordenadas por nombre para el selector (el catálogo las da por `id`), sin distinguir mayúsculas ni
 * tildes, y con el `id` para desempatar: así el orden es total. Ver [sortKey].
 */
fun sortedByName(categories: List<Category>): List<Category> =
    categories.sortedWith(compareBy<Category> { sortKey(it.name) }.thenBy { it.id })

/**
 * Clave de orden en español sin `Collator` (es de `java.text`, de la JVM, y no está en `commonMain`). Pasa a
 * minúsculas y saca las tildes de á, é, í, ó, ú y ü. La ñ va entre la n y la o: se reemplaza por "n~", porque `~` va
 * después de las letras a–z. Otras letras con diacríticos que no son del español (ç, à) no se pliegan y quedan
 * después de la z. Sin esto, `sortedBy { it.name }` compara puntos de código y pondría "Óptica" después de "Zoología".
 */
internal fun sortKey(name: String): String = buildString {
    for (c in name.lowercase()) {
        when (c) {
            'á' -> append('a')
            'é' -> append('e')
            'í' -> append('i')
            'ó' -> append('o')
            'ú', 'ü' -> append('u')
            'ñ' -> append("n~")
            else -> append(c)
        }
    }
}

/** El nombre de una categoría, con la marca si está deshabilitada (CU-04, paso 1). */
fun categoryLabel(name: String, enabled: Boolean): String = if (enabled) name else "$name (deshabilitada)"

/**
 * El mensaje de un error de la búsqueda (CU-04, tabla 6b). El 401 no tiene mensaje propio: `ApiCaller` ya cerró la
 * sesión y `App` vuelve al login con el aviso. El resto, el mensaje común, que dice que falló el servicio de catálogo y
 * ya resuelve `503 CATALOG_NOT_INITIALIZED` con su `Retry-After`.
 */
fun searchErrorMessage(error: ApiError): String? = when {
    error is ApiError.Http && error.status == 401 -> null
    error is ApiError.Http && error.status == 400 && error.code == "VALIDATION_ERROR" -> "Revisá los filtros"
    else -> commonErrorMessage(error)
}

/**
 * La causa de que fallaran las categorías (CU-04, 1a). La pestaña la muestra debajo de "No se pudieron cargar las
 * categorías". `null` en el 401, como en la búsqueda.
 */
fun categoriesErrorMessage(error: ApiError): String? =
    if (error is ApiError.Http && error.status == 401) null else commonErrorMessage(error)
