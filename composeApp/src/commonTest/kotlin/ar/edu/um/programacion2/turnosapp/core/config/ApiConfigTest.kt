package ar.edu.um.programacion2.turnosapp.core.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApiConfigTest {

    @Test
    fun onlyHttpToTheComputerOrHttpsToAnyHostIsAllowed() {
        val cases = listOf(
            "http://10.0.2.2:8080" to true,
            "http://10.0.2.2:8081" to true,
            "http://localhost:8080" to true,
            "https://turnos.example.com" to true,
            "https://10.0.0.5:8443" to true,
            "http://10.0.0.5:8080" to false,
            "http://turnos.example.com" to false,
            "http://10.0.2.2.example.com" to false,
            "http://localhost@evil.example.com" to false,
            "ftp://localhost" to false,
            "10.0.2.2:8080" to false,
            "" to false,
        )
        for ((url, allowed) in cases) {
            assertEquals(allowed, ApiConfig.isAllowedBaseUrl(url), url)
        }
    }

    @Test
    fun theConfigRefusesAForbiddenUrl() {
        ApiConfig(turnosBaseUrl = "http://10.0.2.2:8080", catalogoBaseUrl = "http://10.0.2.2:8081")

        assertFailsWith<IllegalArgumentException> {
            ApiConfig(turnosBaseUrl = "http://10.0.2.2:8080", catalogoBaseUrl = "http://catalogo.example.com")
        }
    }
}
