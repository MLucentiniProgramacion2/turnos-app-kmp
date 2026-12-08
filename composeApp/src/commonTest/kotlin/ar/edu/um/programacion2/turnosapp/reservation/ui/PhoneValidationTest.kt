package ar.edu.um.programacion2.turnosapp.reservation.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** CU-08, paso 1: la misma regla que `PhoneNumber.of` de turnos (contrato §15.5). Números ficticios. */
class PhoneValidationTest {

    @Test
    fun theSeparatorsAreRemovedAndTheRestFollowsTheContractFormat() {
        val cases = listOf(
            "0000000" to true, // 7 dígitos: el mínimo
            "000000" to false, // 6
            "000000000000000" to true, // 15: el máximo
            "0000000000000000" to false, // 16
            "+0000000" to true, // con + inicial
            "+54 9 (261) 000-00.00" to true, // espacios, paréntesis, guiones y puntos
            "261-000.0000" to true,
            "(261) 000 0000" to true,
            "\t2610000000\n" to true, // tabulador y salto de línea también son \s en Java
            "54+2610000000" to false, // + en el medio
            "++542610000000" to false,
            "261abc0000" to false,
            "261/000/0000" to false, // la barra no es un separador
            "261 0000000" to false, // espacio duro: turnos no lo quita
            "٢٦١٠٠٠٠٠٠٠" to false, // dígitos arábigos: no son [0-9]
            "" to false,
            "   " to false,
        )
        for ((raw, valid) in cases) {
            assertEquals(valid, isValidPhone(raw), "\"$raw\"")
        }
    }

    @Test
    fun whatWasWrittenCannotBeLongerThanFortyCharacters() {
        val forty = "0000000" + " ".repeat(PHONE_MAX_LENGTH - 7)
        assertEquals(40, forty.length)
        assertEquals(true, isValidPhone(forty))
        assertEquals(false, isValidPhone("$forty "))
    }
}
