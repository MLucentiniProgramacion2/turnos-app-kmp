package ar.edu.um.programacion2.turnosapp.main

import ar.edu.um.programacion2.turnosapp.core.session.SessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MainTabRequestsTest {

    private val store = SessionStore().apply { save("token-1") }
    private val requests = MainTabRequests(store)

    @Test
    fun aRequestIsTakenOnceInTheSameSession() {
        requests.request(MainTab.RESERVATIONS)

        assertEquals(MainTab.RESERVATIONS, requests.pending.value?.tab)
        assertEquals(MainTab.RESERVATIONS, requests.take())
        assertNull(requests.pending.value)
        assertNull(requests.take())
    }

    @Test
    fun aRequestIsDroppedWhenTheSessionClosesOrExpires() {
        requests.request(MainTab.RESERVATIONS)
        store.clear()
        assertNull(requests.take())
        assertNull(requests.pending.value)

        store.save("token-1")
        requests.request(MainTab.RESERVATIONS)
        store.expire("token-1")
        assertNull(requests.take())
    }

    @Test
    fun aRequestLeftFromAnotherSessionDoesNotChangeTheTabOfTheNextOne() {
        requests.request(MainTab.RESERVATIONS)
        store.clear()
        // Otro login, incluso con el mismo token: es otra sesión.
        store.save("token-1")

        assertNull(requests.take())
    }

    @Test
    fun withoutASessionARequestIsNeverTaken() {
        store.clear()
        requests.request(MainTab.SEARCH)

        assertNull(requests.take())
    }
}
