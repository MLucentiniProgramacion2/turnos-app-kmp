package ar.edu.um.programacion2.turnosapp.catalog.ui

import ar.edu.um.programacion2.turnosapp.catalog.category
import ar.edu.um.programacion2.turnosapp.catalog.network.model.ProfessionalQuery
import ar.edu.um.programacion2.turnosapp.catalog.network.model.Weekday
import ar.edu.um.programacion2.turnosapp.core.network.ApiError
import ar.edu.um.programacion2.turnosapp.core.network.Service
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchFiltersTest {

    @Test
    fun validateTimeRangeAppliesTheTwoRulesOfTheCatalog() {
        val day = Weekday.TUESDAY
        val noDay = "Elegí un día para usar la franja"
        val notOrdered = "\"Desde\" tiene que ser anterior a \"hasta\""
        val cases: List<Triple<Triple<Weekday?, String?, String?>, String?, String>> = listOf(
            Triple(Triple(null, null, null), null, "sin día ni franja"),
            Triple(Triple(day, null, null), null, "día sin franja"),
            Triple(Triple(day, "08:00", "12:00"), null, "franja ordenada"),
            Triple(Triple(day, "08:00", null), null, "solo desde"),
            Triple(Triple(day, null, "12:00"), null, "solo hasta"),
            Triple(Triple(day, "00:00", "00:30"), null, "la primera media hora"),
            Triple(Triple(day, "12:00", "12:00"), notOrdered, "desde igual a hasta: [12:00, 12:00) está vacía"),
            Triple(Triple(day, "12:30", "08:00"), notOrdered, "desde después de hasta"),
            Triple(Triple(day, "09:30", "10:00"), null, "comparar textos HH:mm es comparar horas"),
            Triple(Triple(null, "08:00", null), noDay, "desde sin día"),
            Triple(Triple(null, null, "12:00"), noDay, "hasta sin día"),
            Triple(Triple(null, "12:00", "08:00"), noDay, "sin día va primero"),
        )
        for ((input, expected, case) in cases) {
            assertEquals(expected, validateTimeRange(input.first, input.second, input.third), case)
        }
    }

    @Test
    fun toQueryOnlyKeepsWhatIsSentAndNormalizesIt() {
        val cases: List<Pair<SearchFilters, ProfessionalQuery>> = listOf(
            SearchFilters() to ProfessionalQuery(),
            SearchFilters(name = "   ") to ProfessionalQuery(),
            SearchFilters(name = "  Ana Pe ") to ProfessionalQuery(name = "Ana Pe"),
            SearchFilters(status = StatusFilter.DISABLED) to ProfessionalQuery(enabled = false),
            SearchFilters(status = StatusFilter.ENABLED) to ProfessionalQuery(enabled = null),
            SearchFilters(categoryId = 7) to ProfessionalQuery(categoryId = 7),
            SearchFilters(day = Weekday.SUNDAY) to ProfessionalQuery(day = Weekday.SUNDAY),
            SearchFilters(day = Weekday.MONDAY, from = "08:00") to ProfessionalQuery(day = Weekday.MONDAY, from = "08:00"),
            SearchFilters(day = Weekday.MONDAY, to = "12:30") to ProfessionalQuery(day = Weekday.MONDAY, to = "12:30"),
            SearchFilters(3, " ana ", StatusFilter.DISABLED, Weekday.FRIDAY, "08:00", "12:00") to
                ProfessionalQuery(3, "ana", false, Weekday.FRIDAY, "08:00", "12:00"),
        )
        for ((filters, expected) in cases) assertEquals(expected, filters.toQuery(), filters.toString())
    }

    @Test
    fun limitNameCutsAt100WithoutBreakingAnEmoji() {
        assertEquals("a".repeat(100), limitName("a".repeat(150)), "150 letras quedan en 100")
        assertEquals("a".repeat(100), limitName("a".repeat(100)), "100 justas no cambian")
        assertEquals("Ana", limitName("Ana"))

        val emoji = "😀" // 😀: dos unidades UTF-16 (un par de surrogates)
        val withEmoji = limitName("a".repeat(99) + emoji)
        assertEquals("a".repeat(99), withEmoji, "99 letras más un emoji quedan en 99")
        assertFalse(withEmoji.last().isHighSurrogate(), "sin medio carácter al final")

        val emojiInside = "a".repeat(98) + emoji + "bbb"
        assertEquals("a".repeat(98) + emoji, limitName(emojiInside), "un emoji que entra entero se conserva")

        val spaced = "  " + "a".repeat(100) + "  "
        val sent = SearchFilters(name = limitName(spaced)).toQuery().name!!
        assertTrue(sent.length <= NAME_MAX_LENGTH, "${sent.length}")
        assertEquals(sent.trim(), sent, "sin espacios en los extremos")
    }

    @Test
    fun theTimeMenusGoEveryHalfHour() {
        val from = fromOptions()
        assertEquals(48, from.size)
        assertEquals("00:00", from.first())
        assertEquals("23:30", from.last())
        assertEquals("00:30", from[1])
        assertEquals("10:00", from[20])

        val to = toOptions()
        assertEquals(47, to.size)
        assertEquals("00:30", to.first(), "sin 00:00: [desde, 00:00) nunca es válida")
        assertEquals("23:30", to.last())
    }

    @Test
    fun categoriesAreSortedByNameIgnoringCaseAndAccentsWithIdAsTieBreak() {
        val categories = listOf(
            category(1, "Zoología"),
            category(2, "Óptica"),
            category(9, "Clínica"),
            category(4, "cardiología"),
            category(5, "Ñandú"),
            category(6, "Nutrición"),
            category(7, "Odontología"),
            category(3, "clínica"),
            category(8, "Úlceras"),
        )

        assertEquals(
            listOf(4L, 3L, 9L, 6L, 5L, 7L, 2L, 8L, 1L),
            sortedByName(categories).map { it.id },
            "cardiología, clínica (3), Clínica (9), Nutrición, Ñandú, Odontología, Óptica, Úlceras, Zoología",
        )
    }

    @Test
    fun aDisabledCategoryHasItsMark() {
        assertEquals("Cardiología", categoryLabel("Cardiología", enabled = true))
        assertEquals("Cardiología (deshabilitada)", categoryLabel("Cardiología", enabled = false))
    }

    @Test
    fun searchErrorMessagesFollowTable6b() {
        val notInitialized = buildJsonObject { put("code", JsonPrimitive("CATALOG_NOT_INITIALIZED")) }
        val validation = buildJsonObject { put("code", JsonPrimitive("VALIDATION_ERROR")) }
        val cases: List<Pair<ApiError, String?>> = listOf(
            http(401) to null,
            http(400, validation) to "Revisá los filtros",
            http(400) to "No se pudo completar la operación en el servicio de catálogo",
            http(403) to "No tenés permiso para esta operación",
            http(503, notInitialized, retryAfter = 60) to "El catálogo todavía no está disponible. Probá en 60 segundos",
            http(503, notInitialized) to "El catálogo todavía no está disponible. Probá en un rato",
            http(500) to "El servicio de catálogo tuvo un error. Probá de nuevo",
            ApiError.CouldNotConnect(Service.CATALOGO) to "No se pudo conectar con el servicio de catálogo",
            ApiError.NoResponse(Service.CATALOGO) to "El servicio de catálogo no respondió",
            ApiError.Unreadable(Service.CATALOGO) to "El servicio de catálogo respondió algo inesperado",
        )
        for ((error, expected) in cases) assertEquals(expected, searchErrorMessage(error), error.toString())
    }

    @Test
    fun categoriesErrorMessagesAreTheCommonOnesWithout401() {
        val validation = buildJsonObject { put("code", JsonPrimitive("VALIDATION_ERROR")) }
        val cases: List<Pair<ApiError, String?>> = listOf(
            http(401) to null,
            // Las categorías no tienen filtros: un 400 no es "Revisá los filtros".
            http(400, validation) to "No se pudo completar la operación en el servicio de catálogo",
            ApiError.CouldNotConnect(Service.CATALOGO) to "No se pudo conectar con el servicio de catálogo",
            ApiError.NoResponse(Service.CATALOGO) to "El servicio de catálogo no respondió",
        )
        for ((error, expected) in cases) assertEquals(expected, categoriesErrorMessage(error), error.toString())
    }

    private fun http(status: Int, body: kotlinx.serialization.json.JsonObject? = null, retryAfter: Long? = null) =
        ApiError.Http(Service.CATALOGO, status, body, retryAfter)
}
