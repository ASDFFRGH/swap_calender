package jp.swapcalendar

import jp.swapcalendar.data.PairSettings
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PairSettingsVisibilityTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `updating from legacy settings uses the new display defaults and keeps saved holdings`() {
        val settings = json.decodeFromString<PairSettings>(
            """{
                "order": ["USD/JPY", "TRY/JPY"],
                "hidden": ["TRY/JPY"],
                "quantities": {"USD/JPY": 10000},
                "heldOn": {"USD/JPY": "2026-09-01"}
            }""".trimIndent(),
        )

        assertTrue(settings.isVisible("MXN/JPY"))
        assertTrue(settings.isVisible("TRY/JPY"))
        assertFalse(settings.isVisible("USD/JPY"))
        assertEquals(listOf("USD/JPY", "TRY/JPY"), settings.order)
        assertEquals(10_000L, settings.quantities["USD/JPY"])
        assertEquals("2026-09-01", settings.heldOn["USD/JPY"])
    }

    @Test
    fun `explicit show and hide choices survive saving and reloading`() {
        val settings = PairSettings(visibilityOverrides = mapOf("USD/JPY" to true, "MXN/JPY" to false))
        val restored = json.decodeFromString<PairSettings>(json.encodeToString(settings))

        assertTrue(restored.isVisible("USD/JPY"))
        assertTrue(restored.isVisible("TRY/JPY"))
        assertFalse(restored.isVisible("MXN/JPY"))
        assertFalse(restored.isVisible("EUR/JPY"))
    }
}
