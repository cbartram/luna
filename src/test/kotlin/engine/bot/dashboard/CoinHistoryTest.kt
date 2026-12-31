package engine.bot.dashboard

import engine.coins.CoinFlow
import engine.coins.CoinFlows
import engine.coins.CoinSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant

/**
 * Tests the days of the made and removed coins, also across a restart.
 *
 * @author cbartram
 */
class CoinHistoryTest {

    @TempDir
    lateinit var folder: Path

    private val noon = Instant.parse("2026-12-30T12:00:00Z")

    private fun made(amount: Long, source: CoinSource = CoinSource.ALCHEMY) =
        CoinFlows(mapOf(source to CoinFlow(made = amount)), emptyMap())

    private fun removed(amount: Long) =
        CoinFlows(mapOf(CoinSource.SHOP_PURCHASES to CoinFlow(removed = amount)), emptyMap())

    @Test
    fun `a day adds up its records and checks them against the coins`() {
        val history = CoinHistory(folder)
        history.add(noon, made(999), 1_000)
        history.add(noon.plusSeconds(60), made(100), null)
        history.add(noon.plusSeconds(120), removed(30), 1_090)

        val day = history.days().single()
        assertEquals("2026-12-30", day.day)
        assertEquals(mapOf("alchemy" to 1_099L), day.made)
        assertEquals(mapOf("shop_purchases" to 30L), day.removed)
        // What came before the first count is part of the number that the day starts from.
        assertEquals(70L, day.counted)
        assertEquals(90L, day.change)
        assertEquals(20L, day.unexplained)
    }

    @Test
    fun `the counts survive a restart`() {
        CoinHistory(folder).add(noon, made(5), 100)

        val history = CoinHistory(folder)
        history.load(noon.plusSeconds(60))
        history.add(noon.plusSeconds(120), made(40), 140)

        val day = history.days().single()
        assertEquals(mapOf("alchemy" to 45L), day.made)
        assertEquals(40L, day.counted)
        assertEquals(0L, day.unexplained)
    }

    @Test
    fun `the next day starts from the last count of the day before, with the newest first`() {
        val history = CoinHistory(folder)
        val evening = Instant.parse("2026-12-30T23:50:00Z")
        history.add(evening, made(1), 100)
        history.add(evening.plusSeconds(60), made(10), null)
        history.add(evening.plusSeconds(3_600), made(20), 130)

        val (today, before) = history.days()
        assertEquals("2026-12-31", today.day)
        assertEquals(30L, today.counted)
        assertEquals(30L, today.change)
        assertEquals(0L, today.unexplained)
        assertNull(before.change)
    }

    @Test
    fun `an empty record is not written`() {
        val history = CoinHistory(folder)
        history.add(noon, CoinFlows(emptyMap(), emptyMap()), null)
        assertEquals(emptyList<CoinDay>(), history.days())
    }
}
