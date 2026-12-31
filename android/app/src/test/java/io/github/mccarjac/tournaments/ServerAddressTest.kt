package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.auth.normaliseServerAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    @Test
    fun `addresses are reduced to the base URL`() {
        val cases = mapOf(
            "cloud.example.com" to "https://cloud.example.com",
            "  https://Cloud.Example.com/  " to "https://cloud.example.com",
            "http://192.168.1.5:8080" to "http://192.168.1.5:8080",
            "example.com/nextcloud/" to "https://example.com/nextcloud",
            "https://example.com/nextcloud/index.php/apps/tournaments/#/12" to "https://example.com/nextcloud",
            "https://example.com/apps/files/?dir=/" to "https://example.com",
            "https://example.com/login?clear=1" to "https://example.com",
        )
        cases.forEach { (input, expected) -> assertEquals(input, expected, normaliseServerAddress(input)) }
    }

    @Test
    fun `nonsense is rejected`() {
        listOf("", "   ", "my cloud", "ftp://example.com", "https://", "https://user:pw@example.com").forEach {
            assertNull(it, normaliseServerAddress(it))
        }
    }
}
