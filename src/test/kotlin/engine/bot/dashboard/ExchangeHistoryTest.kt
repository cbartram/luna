package engine.bot.dashboard

import engine.exchange.ExchangeOffer
import engine.exchange.OfferType
import io.luna.game.model.World
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.time.Duration
import java.time.Instant

/**
 * @author cbartram
 */
class ExchangeHistoryTest {

    @TempDir
    lateinit var folder: Path

    private fun time(text: String) = Instant.parse(text).toEpochMilli()

    private fun fill(time: Long, quantity: Int = 1, buy: Long = 2, sell: Long = 1, buyer: String? = "b",
                     seller: String? = "s", tax: Long = 0, price: Int = 100, again: Boolean = false) =
        FillRecord(time, 7, quantity, price, tax, 90, buyer, seller, buy, sell, 1_000, 2_000, again)

    private fun history(now: Long) = ExchangeHistory(folder).also { it.load(now) }

    private fun files() = Files.list(folder).use { files -> files.map { it.fileName.toString() }.sorted().toList() }

    @Test
    fun historySurvivesARestartAndACutLine() {
        val day = time("2026-12-20T23:59:59Z")
        val first = history(day)
        first.add(fill(day, 3))
        first.add(fill(day + 2_000, 4))
        first.add(OfferRecord(day, 1, "s", false, 7, 3, 3, 100, 300, 0, day - 5_000, OfferRecord.FILLED))
        first.add(MarketSample(day, 2, 3, 4))
        assertEquals(listOf("exchange-fills-2026-12-20.jsonl", "exchange-fills-2026-12-21.jsonl",
            "exchange-market-2026-12-20.jsonl", "exchange-offers-2026-12-20.jsonl"), files())
        // The server was killed in the middle of a line.
        Files.writeString(folder.resolve("exchange-fills-2026-12-21.jsonl"), "{\"time\":17", APPEND)

        val second = history(day + 10_000)
        assertEquals(listOf(3, 4), second.fills(0).map { it.quantity })
        second.add(fill(day + 20_000, 5))
        val third = history(day + 30_000)
        assertEquals(listOf(3, 4, 5), third.fills(0).map { it.quantity })
        assertEquals(5_000, third.offersOfBot("s", 0).single().age)
        assertEquals(5_000, third.ended(0).single().age)
        assertEquals(2, third.marketAt(day + 1, 10)?.openOffers)
        assertNull(third.marketAt(day - 1, 10))
    }

    @Test
    fun filesOlderThanSevenDaysAreDeletedAlsoWithoutNewRecords() {
        val start = time("2026-12-01T12:00:00Z")
        val first = history(start)
        first.add(fill(start))
        first.add(fill(time("2026-12-05T12:00:00Z")))

        val later = history(time("2026-12-10T00:00:00Z"))
        assertEquals(listOf("exchange-fills-2026-12-05.jsonl"), files())
        assertEquals(1, later.fills(0).size)
        // The exchange may be off and empty, with nothing to write.
        later.prune(time("2026-12-20T00:00:00Z"))
        assertEquals(emptyList<String>(), files())
        assertEquals(0, later.fills(0).size)
    }

    @Test
    fun fillsOfTheSameTwoOffersCountAsOneTrade() {
        val now = time("2026-12-20T12:30:00Z")
        val records = history(now)
        records.add(fill(now - 20_000, 3, tax = 6, again = true))
        records.add(fill(now - 10_000, 4, tax = 8))
        records.add(fill(now, 1, buy = 3, seller = null))
        val economy = EconomyHistory(folder, records) { "Item $it" }

        val day = economy.snapshot(HistorySpan.of("24"), Instant.ofEpochMilli(now), emptyList())
        assertEquals(2, day.trades)
        assertEquals(2, day.exchangeTrades)
        assertEquals(listOf(1L, 7L), day.latest.map { trade -> (trade.gave + trade.got).first { it.id == 7 }.amount })
        assertEquals(14L, day.latest[1].tax)
        assertEquals(2, day.traded.single().trades)
        assertEquals(8, day.traded.single().amount)
        // Whoever bought from a real player is the one that is named.
        assertEquals("b", day.latest[0].trader)
        assertNull(day.latest[0].partner)
        // A sale by hand in the same hour counts in the whole, but not in what was on the exchange.
        economy.traded(TradeSample(now - 5_000, "c", "d", listOf(TradedStack(7, 5, 450)),
            listOf(TradedStack(BotIndex.COINS, 1_000, 1_000))))
        val volume = economy.item(7, HistorySpan.of("24"), Instant.ofEpochMilli(now)) { 90 }!!.volume.single()
        assertEquals(listOf(3L, 13L, 1_800L, 2L, 8L, 800L), listOf(volume.trades.toLong(), volume.sold, volume.coins,
            volume.exchangeTrades.toLong(), volume.exchangeAmount, volume.exchangeCoins))
    }

    private fun botAnswer(records: ExchangeHistory, now: Long): ExchangeBotSnapshot {
        val copy = ExchangeCopy(Instant.ofEpochMilli(now), true, false, emptyList(), emptySet(), emptySet(), emptyMap())
        return ExchangeSnapshots(EconomyHistory(folder, records) { "Item $it" }) { "Item $it" }
            .bot(copy, HistorySpan.of("24"), "b", emptyList())
    }

    @Test
    fun aSaleOverSeveralLotsTakesTheOldestFirst() {
        val now = time("2026-12-20T12:00:00Z")
        val records = history(now)
        records.add(fill(now - 3_000, 10, buy = 1, sell = 2, price = 50))
        records.add(fill(now - 2_000, 10, buy = 3, sell = 4, price = 60))
        records.add(fill(now - 1_000, 15, buy = 5, sell = 6, buyer = "s", seller = "b", price = 80, tax = 15))

        // 10 cost 50 and 5 cost 60, each sold for 80 less 1 of tax.
        assertEquals(10 * 29L + 5 * 19L, botAnswer(records, now).profit)
    }

    @Test
    fun aSaleWithoutAKnownPurchaseBringsNoProfit() {
        val now = time("2026-12-20T12:00:00Z")
        val records = history(now)
        records.add(fill(now - 2_000, 4, buy = 1, sell = 2, price = 50))
        records.add(fill(now - 1_000, 10, buy = 3, sell = 4, buyer = null, seller = "b", price = 80))

        val bot = botAnswer(records, now)
        assertEquals(4 * 30L to 800L, bot.profit to bot.earned)
        // Only what has a known purchase was bought and sold again.
        assertEquals(4L, bot.items.single().resold)
    }

    @Test
    fun aPurchaseFromBeforeTheTimeCountsAsLongAsItIsKept() {
        val now = time("2026-12-20T12:00:00Z")
        val old = now - Duration.ofDays(3).toMillis()
        val records = history(old)
        records.add(fill(old, 5, buy = 1, sell = 2, price = 50))
        records.add(fill(now - 1_000, 5, buy = 3, sell = 4, price = 70))
        records.add(fill(now, 5, buy = 5, sell = 6, buyer = "s", seller = "b", price = 80))
        assertEquals(150, botAnswer(records, now).profit)

        // Five days on the older purchase is gone, so the sales take the cost of the later one.
        records.prune(now + Duration.ofDays(5).toMillis())
        assertEquals(50, botAnswer(records, now).profit)
    }

    @Test
    fun onlySoManyRecordsAreHeldAndSinceSaysFromWhenOn() {
        val now = time("2026-12-20T12:00:00Z")
        val records = ExchangeHistory(folder, mostFills = 3)
        assertNull(records.since())
        for (i in 0..4) records.add(fill(now + i, i + 1, buy = 10L + i))

        assertEquals(listOf(3, 4, 5), records.fills(0).map { it.quantity })
        assertEquals(listOf(3, 4, 5), records.fillsOfBot("b", 0).map { it.quantity })
        assertEquals(listOf(3, 4, 5), records.fillsOfItem(7, 0).map { it.quantity })
        assertEquals(now + 2, records.since())
        // The files still have all of them, and a restart holds as few again.
        val again = ExchangeHistory(folder, mostFills = 3).also { it.load(now + 10) }
        assertEquals(listOf(3, 4, 5), again.fills(0).map { it.quantity })
    }

    @Test
    fun ofTheEndedOffersOfABotOnlyTheLastAreHeld() {
        val now = time("2026-12-20T12:00:00Z")
        val records = ExchangeHistory(folder, mostEnded = 150)
        for (i in 0L until 200) {
            records.add(OfferRecord(now + i, i, "b", true, 7, 1, 1, 100, 100, 0, now, OfferRecord.FILLED))
        }

        assertEquals((100L until 200).toList(), records.offersOfBot("b", 0).map { it.offer })
        assertEquals(150, records.ended(0).size)
        assertEquals(now + 50, records.since())
        // The newest one that is missing ended at now + 99.
        assertTrue(records.hasMoreOffersOfBot("b", now + 99))
        assertFalse(records.hasMoreOffersOfBot("b", now + 100))
        assertFalse(records.hasMoreOffersOfBot("s", 0))
    }

    @Test
    fun recordsAreCompleteOnlyFromAfterAGap() {
        val start = time("2026-12-20T00:00:00Z")
        val minute = Duration.ofMinutes(1).toMillis()
        val records = history(start)
        records.add(fill(start))
        records.add(MarketSample(start, 0, 0, 0))
        records.add(MarketSample(start + 60 * minute, 0, 0, 0))
        assertEquals(start, records.since())

        // The dashboard was off for two hours.
        records.add(MarketSample(start + 180 * minute, 0, 0, 0))
        records.add(MarketSample(start + 190 * minute, 0, 0, 0))
        assertEquals(start + 180 * minute, records.since())
        assertEquals(start + 180 * minute, history(start + 200 * minute).since())
    }

    @Test
    fun theMarketOfSevenDaysAgoIsStillThere() {
        val start = time("2026-12-10T12:00:00Z")
        val records = history(start)
        val tenMinutes = Duration.ofMinutes(10).toMillis()
        val week = Duration.ofDays(7).toMillis()
        // The looks drift, as those of a running server do, so none lies exactly 7 days before another one.
        fun timeOf(i: Long) = start + i * tenMinutes + i
        val newest = week / tenMinutes + 3
        for (i in 0..newest) records.add(MarketSample(timeOf(i), i.toInt(), 0, 0))
        val now = timeOf(newest)

        assertEquals(3, records.marketAt(now - week, Duration.ofHours(1).toMillis())?.openOffers)
    }

    @Test
    fun theLatestTradesAreWholeAndOnlyTheLast() {
        val fills = listOf(fill(1, 1, buy = 1, again = true), fill(2, 1, buy = 2), fill(3, 1, buy = 3),
            fill(4, 2, buy = 1).also { it.previous = 1 })

        assertEquals(listOf(listOf(3L), listOf(1L, 4L)), lastTrades(fills, 2, 0).map { trade -> trade.map { it.time } })
    }

    @Test
    fun aChangeThatCannotBeRecordedIsLeftOut() {
        val world = org.mockito.Mockito.mock(World::class.java)
        org.mockito.Mockito.`when`(world.bots).thenThrow(IllegalStateException("a name"))
        val offer = ExchangeOffer(1, "a player", OfferType.SELL, 7, 2, 100, 0, 1_000)

        ExchangeRecorder().heard(world, engine.exchange.ExchangeEvent.Aborted(offer, 4_000))
    }

    @Test
    fun whatIsHeardEarlyWaits() {
        val records = history(0)
        val recorder = ExchangeRecorder()
        val world = org.mockito.Mockito.mock(World::class.java, org.mockito.Mockito.RETURNS_DEEP_STUBS)
        org.mockito.Mockito.`when`(world.bots.exists("s")).thenReturn(true)
        org.mockito.Mockito.`when`(world.playerMap).thenReturn(HashMap())
        val offer = ExchangeOffer(1, "s", OfferType.SELL, 7, 2, 100, 0, 1_000)
        recorder.heard(world, engine.exchange.ExchangeEvent.Aborted(offer, 4_000))
        recorder.heard(world, engine.exchange.ExchangeEvent.Aborted(offer.copy(account = "a player"), 4_000))
        assertEquals(0, records.ended(0).size)

        recorder.follow(records) { it.run() }
        assertEquals(1, records.offersOfBot("s", 0).size)
        assertEquals(1, records.ended(0).size)
    }

    @Test
    fun whatOffersHoldIsCountedOnce() {
        val buy = ExchangeOffer(1, "b", OfferType.BUY, 7, 10, 100, 0, 0, filled = 4, coins = 400, readyItems = 4)
        val sell = ExchangeOffer(2, "b", OfferType.SELL, 7, 5, 100, 1, 0, filled = 2, readyCoins = 3_000_000_000)

        // 6 x 100 coins and 4 items of the buy offer, 3 items and the coins of the sell offer.
        assertEquals(Holdings(3_000_000_600, 70), Holdings.of(listOf(buy, sell)) { 10 })
    }
}
