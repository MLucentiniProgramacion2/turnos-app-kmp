package ar.edu.um.programacion2.turnosapp.auth.ui

import ar.edu.um.programacion2.turnosapp.auth.network.model.RegisterRequest
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.EMAIL
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.FIRST_NAME
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.IMAGE_URL
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.LAST_NAME
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.LOGIN
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.PASSWORD
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterField.PASSWORD_CONFIRMATION
import ar.edu.um.programacion2.turnosapp.auth.ui.RegisterMessages as M
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RegisterValidationTest {

    private val valid = RegisterForm(
        login = "ana_p",
        password = "clave-de-prueba",
        passwordConfirmation = "clave-de-prueba",
        firstName = "Ana",
        lastName = "Pérez",
        email = "ana@example.com",
    )

    @Test
    fun aValidFormHasNoErrors() {
        assertEquals(emptyMap(), validateRegistration(valid))
    }

    @Test
    fun eachRuleAtItsLimits() {
        val cases: List<Pair<RegisterForm, Map<RegisterField, String>>> = listOf(
            // usuario: de 3 a 50, recortado
            valid.copy(login = "") to mapOf(LOGIN to M.LOGIN_EMPTY),
            valid.copy(login = "   ") to mapOf(LOGIN to M.LOGIN_EMPTY),
            valid.copy(login = "ab") to mapOf(LOGIN to M.LOGIN_LENGTH),
            valid.copy(login = " ab ") to mapOf(LOGIN to M.LOGIN_LENGTH),
            valid.copy(login = "abc") to emptyMap(),
            valid.copy(login = "a".repeat(50)) to emptyMap(),
            valid.copy(login = "a".repeat(51)) to mapOf(LOGIN to M.LOGIN_LENGTH),
            // los caracteres del usuario los decide turnos (4d)
            valid.copy(login = "ana+test@example.com") to emptyMap(),
            // contraseña: de 4 a 100, sin recortar, y las dos iguales
            valid.copy(password = "", passwordConfirmation = "") to
                mapOf(PASSWORD to M.PASSWORD_EMPTY, PASSWORD_CONFIRMATION to M.CONFIRMATION_EMPTY),
            valid.copy(password = "abc", passwordConfirmation = "abc") to mapOf(PASSWORD to M.PASSWORD_LENGTH),
            valid.copy(password = "abcd", passwordConfirmation = "abcd") to emptyMap(),
            valid.copy(password = "a".repeat(100), passwordConfirmation = "a".repeat(100)) to emptyMap(),
            valid.copy(password = "a".repeat(101), passwordConfirmation = "a".repeat(101)) to
                mapOf(PASSWORD to M.PASSWORD_LENGTH),
            valid.copy(password = "    ", passwordConfirmation = "    ") to emptyMap(),
            valid.copy(passwordConfirmation = "otra-clave") to mapOf(PASSWORD_CONFIRMATION to M.CONFIRMATION_MISMATCH),
            // nombre y apellido: de 2 a 50, recortados (DPT-02)
            valid.copy(firstName = "") to mapOf(FIRST_NAME to M.FIRST_NAME_EMPTY),
            valid.copy(firstName = " A ") to mapOf(FIRST_NAME to M.FIRST_NAME_LENGTH),
            valid.copy(firstName = "Al") to emptyMap(),
            valid.copy(firstName = "a".repeat(51)) to mapOf(FIRST_NAME to M.FIRST_NAME_LENGTH),
            valid.copy(lastName = "") to mapOf(LAST_NAME to M.LAST_NAME_EMPTY),
            valid.copy(lastName = "P") to mapOf(LAST_NAME to M.LAST_NAME_LENGTH),
            valid.copy(lastName = "a".repeat(50)) to emptyMap(),
            // email: con forma de email, de 5 a 254
            valid.copy(email = "") to mapOf(EMAIL to M.EMAIL_EMPTY),
            valid.copy(email = "ana.example.com") to mapOf(EMAIL to M.EMAIL_INVALID),
            valid.copy(email = "ana@") to mapOf(EMAIL to M.EMAIL_INVALID),
            valid.copy(email = "a na@example.com") to mapOf(EMAIL to M.EMAIL_INVALID),
            valid.copy(email = "a@b") to mapOf(EMAIL to M.EMAIL_LENGTH),
            valid.copy(email = "a@b.c") to emptyMap(),
            valid.copy(email = " ana@example.com ") to emptyMap(),
            valid.copy(email = "a".repeat(245) + "@example.com") to mapOf(EMAIL to M.EMAIL_LENGTH),
            // URL de la foto: opcional, hasta 256
            valid.copy(imageUrl = "   ") to emptyMap(),
            valid.copy(imageUrl = "x".repeat(256)) to emptyMap(),
            valid.copy(imageUrl = "x".repeat(257)) to mapOf(IMAGE_URL to M.IMAGE_URL_LENGTH),
        )
        for ((form, expected) in cases) {
            assertEquals(expected, validateRegistration(form), form.toString())
        }
    }

    @Test
    fun theRequestIsTrimmedExceptThePasswordsAndHasNoBlankImageUrl() {
        val form = valid.copy(
            login = " ana_p ",
            password = " clave ",
            passwordConfirmation = " clave ",
            firstName = " Ana ",
            lastName = " Pérez ",
            email = " ana@example.com ",
            imageUrl = "  ",
        )

        assertEquals(
            RegisterRequest("ana_p", " clave ", "Ana", "Pérez", "ana@example.com", langKey = "es", imageUrl = null),
            form.toRequest(),
        )
        assertEquals("https://example.com/a.png", valid.copy(imageUrl = " https://example.com/a.png ").toRequest().imageUrl)
    }

    @Test
    fun thePasswordsAreNotInToString() {
        val text = valid.toString()

        assertFalse("clave-de-prueba" in text, text)
    }
}
