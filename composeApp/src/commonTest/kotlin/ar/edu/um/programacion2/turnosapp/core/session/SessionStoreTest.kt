package ar.edu.um.programacion2.turnosapp.core.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionStoreTest {

    private val store = SessionStore()

    @Test
    fun startsWithoutSessionAndWithoutNotice() {
        assertNull(store.session.value)
        assertNull(store.token)
        assertFalse(store.expired.value)
    }

    @Test
    fun saveOpensTheSession() {
        store.save("token-1")

        assertEquals(Session("token-1"), store.session.value)
        assertEquals("token-1", store.token)
    }

    @Test
    fun expireWithTheCurrentTokenClosesTheSessionWithTheNotice() {
        store.save("token-1")

        store.expire("token-1")

        assertNull(store.session.value)
        assertTrue(store.expired.value)
    }

    @Test
    fun aNewTokenClearsTheExpiredNotice() {
        store.save("token-1")
        store.expire("token-1")

        store.save("token-2")

        assertFalse(store.expired.value, "un login normal no muestra el aviso de sesión vencida")
        assertEquals("token-2", store.token)
    }

    @Test
    fun aLate401WithAnOldTokenDoesNotCloseTheNewSession() {
        store.save("token-1")
        store.save("token-2")

        store.expire("token-1")

        assertEquals("token-2", store.token)
        assertFalse(store.expired.value)
    }

    @Test
    fun aLate401AfterLogoutDoesNotShowTheNotice() {
        store.save("token-1")
        store.clear()

        store.expire("token-1")

        assertNull(store.session.value)
        assertFalse(store.expired.value)
    }

    @Test
    fun clearClosesTheSessionWithoutNotice() {
        store.save("token-1")

        store.clear()

        assertNull(store.session.value)
        assertFalse(store.expired.value)
    }

    @Test
    fun theTokenIsNotInToString() {
        assertEquals("Session(token=***)", Session("eyJ.secreto").toString())
    }
}
