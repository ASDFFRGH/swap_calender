package jp.swapcalendar

import jp.swapcalendar.data.ClosedHolding
import jp.swapcalendar.data.PairSettings
import jp.swapcalendar.data.PositionSide
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class HoldingQuantityTest {
    private val today = LocalDate.of(2026, 9, 10)

    @Test
    fun `accepts plain grouped and full width quantities without rounding`() {
        assertEquals(12_345L, parseHoldingQuantity("12345"))
        assertEquals(12_345L, parseHoldingQuantity(" 12,345 "))
        assertEquals(12_345L, parseHoldingQuantity("１２，３４５"))
        assertEquals(0L, parseHoldingQuantity("0"))
        assertEquals(Long.MAX_VALUE, parseHoldingQuantity("9,223,372,036,854,775,807"))
    }

    @Test
    fun `rejects inputs that could silently change the quantity`() {
        listOf("", "-100", "10.5", "1,23", "1,000 USD", "9,223,372,036,854,775,808").forEach { input ->
            assertNull(parseHoldingQuantity(input), input)
        }
    }

    @Test
    fun `updates quantity and side while preserving the holding date and other pairs`() {
        val current = PairSettings()
            .withHolding("USD/JPY", 10_000, PositionSide.BUY, today.minusDays(3))
            .withHolding("EUR/JPY", 5_000, PositionSide.SELL, today)

        val updated = current.withHolding("USD/JPY", 20_000, PositionSide.SELL, today)

        assertEquals("2026-09-07", updated.heldOn["USD/JPY"])
        assertEquals("2026-09-10", updated.heldOn["EUR/JPY"])
        assertEquals(mapOf("USD/JPY" to 20_000L, "EUR/JPY" to 5_000L), updated.quantities)
        assertEquals(PositionSide.SELL, updated.sides["USD/JPY"])
    }

    @Test
    fun `editing a legacy holding leaves its start date unset`() {
        val legacy = PairSettings(quantities = mapOf("USD/JPY" to 10_000L))
        val updated = legacy.withHolding("USD/JPY", 20_000, PositionSide.SELL, today)

        assertEquals(20_000L, updated.quantities["USD/JPY"])
        assertNull(updated.heldOn["USD/JPY"])
    }

    @Test
    fun `clearing an active holding preserves closed history`() {
        val current = PairSettings(
            closedHoldings = listOf(ClosedHolding("USD/JPY", 10_000, PositionSide.BUY, "2026-09-01", "2026-09-05")),
        ).withHolding("USD/JPY", 5_000, PositionSide.SELL, today)

        val cleared = current.withHolding("USD/JPY", 0, PositionSide.SELL, today)

        assertNull(cleared.quantities["USD/JPY"])
        assertNull(cleared.heldOn["USD/JPY"])
        assertEquals(current.closedHoldings, cleared.closedHoldings)
    }
}
