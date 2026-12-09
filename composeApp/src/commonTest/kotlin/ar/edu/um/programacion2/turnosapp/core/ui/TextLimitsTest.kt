package ar.edu.um.programacion2.turnosapp.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TextLimitsTest {

    private val emoji = "😀" // 😀: dos unidades UTF-16 (un par de surrogates)

    @Test
    fun aTextUpToTheLimitDoesNotChange() {
        assertEquals("", limitUtf16("", 500))
        assertEquals("motivo", limitUtf16("motivo", 500))
        assertEquals("a".repeat(500), limitUtf16("a".repeat(500), 500), "500 justas no cambian")
        // Un emoji que termina justo en el límite entra entero.
        assertEquals("a".repeat(498) + emoji, limitUtf16("a".repeat(498) + emoji, 500))
    }

    @Test
    fun aLongerTextIsCutAtTheLimit() {
        assertEquals("a".repeat(500), limitUtf16("a".repeat(501), 500))
        assertEquals("a".repeat(500), limitUtf16("a".repeat(800), 500))
    }

    @Test
    fun anEmojiOnTheBorderIsNotSplit() {
        val cut = limitUtf16("a".repeat(499) + emoji + "b", 500)

        assertEquals("a".repeat(499), cut, "499 letras más un emoji quedan en 499")
        assertFalse(cut.last().isHighSurrogate(), "sin medio carácter al final")
    }
}
