package ar.edu.um.programacion2.turnosapp

import ar.edu.um.programacion2.turnosapp.auth.ui.LoginScreen
import ar.edu.um.programacion2.turnosapp.main.MainScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AppNavigationTest {

    @Test
    fun theRootScreenFollowsTheSession() {
        assertIs<MainScreen>(rootScreenFor(loggedIn = true))
        assertIs<LoginScreen>(rootScreenFor(loggedIn = false))
    }

    @Test
    fun thePileIsReplacedOnlyWhenItStartsWithTheWrongScreen() {
        val cases = listOf(
            Triple(LoginScreen(), false, true),
            Triple(MainScreen(), true, true),
            Triple(MainScreen(), false, false), // cerró sesión o venció: al login
            Triple(LoginScreen(), true, false), // inició sesión: a la principal
            Triple(null, false, false),
        )
        for ((root, loggedIn, expected) in cases) {
            assertEquals(expected, hasRootFor(root, loggedIn), "root=$root loggedIn=$loggedIn")
        }
    }
}
