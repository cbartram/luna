package io.luna.net.dashboard

import com.google.common.util.concurrent.MoreExecutors
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import engine.bot.dashboard.BotIndex
import engine.bot.dashboard.BotInsights
import engine.bot.dashboard.ExchangeRecorder
import engine.bot.dashboard.OfferRecord
import engine.exchange.ExchangeResult
import engine.exchange.ExchangeService
import engine.exchange.ExchangeWorld
import engine.exchange.GrandExchange
import engine.exchange.Items
import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferType
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.model.item.Item
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

/**
 * The routes of the dashboard about the Grand Exchange, over an exchange with two bots and a real player.
 *
 * @author cbartram
 */
class ExchangeRoutesTest {

    companion object {
        private const val PLAYER = "zz secret person"
        private const val OTHER_PLAYER = "qq hidden friend"

        private val ROUTES = listOf("/api/exchange", "/api/exchange/items", "/api/exchange/items/$LOGS",
            "/api/exchange/bots/seller_bot")

        @JvmStatic
        @BeforeAll
        fun items() = Items.initialize()

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()
    }

    @TempDir
    lateinit var folder: Path

    private lateinit var dashboard: DashboardFixture

    @BeforeEach
    fun dashboard() {
        dashboard = DashboardFixture(folder.resolve("history"))
        val economy = mock(WorldEconomy::class.java)
        `when`(economy.peekPrice(LOGS)).thenReturn(90L)
        `when`(economy.peekPrice(FEATHER)).thenReturn(3L)
        `when`(economy.peekPrice(COINS)).thenReturn(1L)
        `when`(dashboard.world.economy).thenReturn(economy)
    }

    /**
     * Asks once the shared copy of the exchange is out of date.
     */
    private fun ask(path: String): DashboardFixture.Answer {
        repeat(BotIndex.LASTS_TICKS) { dashboard.tick() }
        val browser = dashboard.connect()
        browser.get(path, "Authorization", "Bearer " + DashboardFixture.TOKEN)?.let { return it }
        dashboard.tick()
        browser.server.runPendingTasks()
        return browser.answer()
    }

    private fun get(path: String): JsonObject {
        val answer = ask(path)
        assertEquals(200, answer.status(), path)
        return answer.json()
    }

    private fun JsonObject.list(name: String): JsonArray = getAsJsonArray(name)

    private fun JsonObject.number(name: String) = get(name).asLong

    private fun JsonArray.objects() = map { it.asJsonObject }

    private fun bot(name: String) {
        dashboard.botNames.add(name)
        `when`(dashboard.bots.exists(name)).thenReturn(true)
    }

    private lateinit var server: ExchangeWorld

    private val accounts = HashMap<String, Bot>()

    /** An exchange whose saved changes reach the dashboard, with the clock of the dashboard. */
    private fun exchange(limits: Boolean = false) {
        server = ExchangeWorld(folder.resolve("world"), limits)
        server.now = dashboard.now.toEpochMilli()
        val service = server.service
        `when`(dashboard.world.exchange).thenReturn(service)
        bot("seller_bot")
        bot("buyer_bot")
        val recorder = ExchangeRecorder()
        recorder.follow(dashboard.insights.exchangeHistory, MoreExecutors.directExecutor())
        service.addSavedListener { recorder.heard(dashboard.world, it) }
        for (name in listOf("seller_bot", "buyer_bot", PLAYER, OTHER_PLAYER)) {
            accounts[name] = server.create(name, listOf(Item(COINS, 1_000_000), Item(LOGS_NOTE, 1_000),
                Item(FEATHER, 1_000)))
        }
    }

    private fun place(account: String, type: OfferType, item: Int, quantity: Int, price: Int) {
        val session = server.service.open(accounts.getValue(account))
        session.setUp(type)
        session.itemId = item
        session.quantity = quantity
        session.price = price
        val result = session.confirm()
        assertTrue(result is ExchangeResult.Placed, result.toString())
        session.close()
        server.settle()
    }

    private fun pass(time: Duration) {
        dashboard.now = dashboard.now.plus(time)
        server.now = dashboard.now.toEpochMilli()
    }

    @Test
    fun routesNeedASignIn() {
        ROUTES.forEach { assertEquals(401, dashboard.connect().get(it).status(), it) }
    }

    @Test
    fun withoutAnExchangeEveryRouteAnswersEmpty() {
        bot("seller_bot")
        for (hours in listOf(24, 168)) {
            ROUTES.forEach {
                val answer = get("$it?hours=$hours")
                assertFalse(answer.get("enabled").asBoolean, it)
                assertEquals(hours.toLong(), answer.number("hours"), it)
            }
        }
        val market = get("/api/exchange")
        assertEquals(0, market.getAsJsonObject("now").number("openOffers"))
        assertEquals(0, market.getAsJsonObject("totals").getAsJsonObject("all").number("trades"))
        assertEquals(0, market.list("latest").size())
        assertEquals(0, get("/api/exchange/items").list("items").size())
        assertEquals(0, get("/api/exchange/items/$LOGS").list("offers").size())
        val bot = get("/api/exchange/bots/seller_bot")
        assertFalse(bot.get("used").asBoolean)
        assertEquals(0, bot.list("offers").size())
    }

    @Test
    fun oldFilesGoAlsoWhileTheExchangeIsOffAndEmpty() {
        exchange()
        server.service.isEnabled = false
        val history = Files.createDirectories(folder.resolve("history"))
        val old = Files.writeString(history.resolve("exchange-fills-2026-12-01.jsonl"), "")

        // What runs every 10 minutes. Closing waits for what it wrote.
        dashboard.insights.price()
        dashboard.insights.close()

        assertFalse(Files.exists(old))
    }

    @Test
    fun badInputIsNotFound() {
        exchange()
        for (id in listOf("-1", "coal", "99999999999", "2000000", "%3Cscript%3E", "1".repeat(500))) {
            val answer = ask("/api/exchange/items/$id")
            assertEquals(404, answer.status(), id)
            assertEquals("There is no such item.", answer.json().get("error").asString)
        }
        val unknown = ask("/api/exchange/bots/nobody")
        assertEquals(404, unknown.status())
        for (name in listOf(PLAYER.replace(" ", "%20"), "a".repeat(2_000), "%3Cb%3E", "%00", "%E2%98%83", "Seller_Bot")) {
            val answer = ask("/api/exchange/bots/$name")
            assertEquals(404, answer.status(), name)
            assertEquals(unknown.body(), answer.body(), name)
        }
        assertFalse(get("/api/exchange/items/$COINS").get("tradeable").asBoolean)
        // A note is its item.
        assertEquals(LOGS.toLong(), get("/api/exchange/items/$LOGS_NOTE").number("id"))
    }

    @Test
    fun theOffersOfOnePriceAreListedAlsoBeyondTheBestOnes() {
        exchange()
        // More sell offers than the route lists, all better than the one at the end.
        repeat(26) { n ->
            val name = "bot_$n"
            bot(name)
            accounts[name] = server.create(name, listOf(Item(LOGS_NOTE, 8)))
            repeat(8) { place(name, SELL, LOGS, 1, 100) }
        }
        place("seller_bot", SELL, LOGS, 3, 150)
        place(PLAYER, SELL, LOGS, 4, 150)
        place("buyer_bot", BUY, LOGS, 2, 90)

        val all = get("/api/exchange/items/$LOGS")
        assertEquals(0, all.list("offers").objects().count { it.number("price") == 150L })

        val deep = get("/api/exchange/items/$LOGS?side=SELL&price=150")
        val offers = deep.list("offers").objects()
        assertEquals(listOf("seller_bot", null), offers.map { it.get("username")?.asString })
        assertEquals(setOf("type", "quantity", "price"), offers[1].keySet())
        assertEquals(all.list("sellLevels"), deep.list("sellLevels"))
        assertFalse(ask("/api/exchange/items/$LOGS?side=SELL&price=150").json().toString().contains(PLAYER))

        // The same limit holds for one price, and a price without offers has none.
        assertEquals(200, get("/api/exchange/items/$LOGS?side=SELL&price=100").list("offers").size())
        assertEquals(0, get("/api/exchange/items/$LOGS?side=BUY&price=150").list("offers").size())
        // What names no step is left aside.
        for (query in listOf("side=SELL", "price=150", "side=sell&price=150", "side=SELL&price=x")) {
            assertEquals(all.list("offers").size(), get("/api/exchange/items/$LOGS?$query").list("offers").size(), query)
        }
    }

    @Test
    fun theOrderBookMatchesTheExchange() {
        exchange()
        place("seller_bot", SELL, LOGS, 10, 100)
        place("seller_bot", SELL, LOGS, 5, 120)
        place(PLAYER, SELL, LOGS, 7, 100)
        place("buyer_bot", BUY, LOGS, 4, 100)
        place("buyer_bot", BUY, LOGS, 20, 80)
        place(OTHER_PLAYER, BUY, FEATHER, 50, 2)

        val item = get("/api/exchange/items/$LOGS")
        val book = server.service.book(LOGS, SELL)
        assertEquals(100, item.number("bestSell"))
        assertEquals(80, item.number("bestBuy"))
        assertEquals(book.sumOf { it.remaining.toLong() }, item.number("offered"))
        assertEquals(20, item.number("wanted"))
        assertEquals(listOf(100L to 13L, 120L to 5L),
            item.list("sellLevels").objects().map { it.number("price") to it.number("quantity") })
        val offers = item.list("offers").objects().filter { it.get("type").asString == "SELL" }
        assertEquals(listOf("seller_bot", null, "seller_bot"), offers.map { it.get("username")?.asString })
        assertEquals(listOf(10L, 7L, 5L), offers.map { it.number("quantity") })
        assertEquals(4, offers[0].number("filled"))
        assertEquals(setOf("type", "quantity", "price"), offers[1].keySet())

        val listed = get("/api/exchange/items").list("items").objects().associateBy { it.number("id").toInt() }
        assertEquals(setOf(LOGS, FEATHER), listed.keys)
        val logs = listed.getValue(LOGS)
        assertEquals(listOf(80L, 100L, 20L, 18L, 1L, 4L, 400L, 100L, 90L), listOf("bestBuy", "bestSell", "wanted",
            "offered", "trades", "quantity", "value", "lastPrice", "guide").map { logs.number(it) })

        val market = get("/api/exchange")
        val now = market.getAsJsonObject("now")
        assertEquals(server.service.offers().count { it.state.name == "OPEN" }.toLong(), now.number("openOffers"))
        // What the bots have in offers, nothing of the players: 1,600 coins of the buy offer and 400 to collect, 11 logs
        // on sale and 4 to collect.
        assertEquals(2_000, now.number("coinsHeld"))
        assertEquals(15 * 90L, now.number("goodsValue"))
        assertEquals(listOf(FEATHER.toLong()), market.list("wanted").objects().map { it.number("id") })
        assertEquals(1, market.getAsJsonObject("totals").number("filledOffers"))
    }

    @Test
    fun noAnswerNamesARealPlayer() {
        exchange()
        place(PLAYER, SELL, LOGS, 5, 100)
        place("buyer_bot", BUY, LOGS, 3, 100)
        place(OTHER_PLAYER, BUY, LOGS, 2, 100)
        place("seller_bot", SELL, FEATHER, 10, 5)
        place(PLAYER, BUY, FEATHER, 10, 5)
        place(OTHER_PLAYER, SELL, FEATHER, 1, 50)
        val answers = (ROUTES + listOf("/api/exchange/items/$FEATHER", "/api/exchange/bots/buyer_bot",
            "/api/economy", "/api/economy/items", "/api/economy/items/$LOGS", "/api/economy/items/$FEATHER"))
            .map { ask("$it?hours=168") }
        answers.forEach {
            assertEquals(200, it.status())
            assertFalse(PLAYER in it.body() || OTHER_PLAYER in it.body(), it.body())
        }
        // The trade of the two players is in none of them.
        val market = get("/api/exchange")
        assertEquals(2, market.getAsJsonObject("totals").getAsJsonObject("exchange").number("trades"))
        assertEquals(2, market.list("latest").size())
        assertEquals(2, get("/api/economy").number("exchangeTrades"))
        val records = dashboard.insights.exchangeHistory
        val named = records.fills(0).flatMap { listOfNotNull(it.buyer, it.seller) } +
            listOf("seller_bot", "buyer_bot", PLAYER, OTHER_PLAYER).flatMap { records.offersOfBot(it, 0) }.map { it.account }
        assertEquals(setOf("buyer_bot", "seller_bot"), named.toSet())
    }

    @Test
    fun tradesShowForADayAndAWeek() {
        exchange()
        fun trade() {
            place("seller_bot", SELL, LOGS, 10, 100)
            place("buyer_bot", BUY, LOGS, 10, 110)
        }
        trade()
        // The records do not reach back to the day before, so there is nothing to compare with.
        assertFalse(get("/api/exchange").has("before"))
        pass(Duration.ofHours(30))
        trade()
        assertEquals(1, get("/api/exchange?hours=24").list("latest").size())
        assertEquals(2, get("/api/exchange?hours=168").list("latest").size())
        pass(Duration.ofHours(25))

        val day = get("/api/exchange?hours=24")
        assertEquals(0, day.list("latest").size())
        assertEquals(1, day.getAsJsonObject("before").getAsJsonObject("all").number("trades"))
        val week = get("/api/exchange?hours=168")
        assertEquals(2, week.list("latest").size())
        assertFalse(week.has("before"))
        assertEquals(0, get("/api/exchange/items/$LOGS?hours=24").list("latest").size())
        assertEquals(2, get("/api/exchange/items/$LOGS?hours=168").list("latest").size())

        val seller = get("/api/exchange/bots/seller_bot?hours=168")
        assertTrue(seller.get("used").asBoolean)
        assertEquals(2_000, seller.number("earned"))
        assertEquals(listOf("filled", "filled"), seller.list("finished").objects().map { it.get("reason").asString })
        assertEquals(0, get("/api/exchange/bots/seller_bot?hours=24").number("earned"))
    }

    @Test
    fun requestsShareOneCopyAndOnlySoManyWait() {
        exchange()
        place("seller_bot", SELL, LOGS, 10, 100)
        assertEquals(1, get("/api/exchange").getAsJsonObject("now").number("openOffers"))
        place("seller_bot", SELL, LOGS, 10, 120)
        // The copy of the last request is not yet out of date.
        val early = dashboard.connect()
        early.get("/api/exchange", "Authorization", "Bearer " + DashboardFixture.TOKEN)
        dashboard.tick()
        early.server.runPendingTasks()
        assertEquals(1, early.answer().json().getAsJsonObject("now").number("openOffers"))

        repeat(BotInsights.MOST_WAITING) {
            dashboard.connect().get("/api/exchange", "Authorization", "Bearer " + DashboardFixture.TOKEN)
        }
        val refused = dashboard.connect()
        val answer = refused.get("/api/exchange", "Authorization", "Bearer " + DashboardFixture.TOKEN)
            ?: refused.server.runPendingTasks().let { refused.answer() }
        assertEquals(503, answer.status())
        dashboard.tick()
        assertEquals(2, get("/api/exchange").getAsJsonObject("now").number("openOffers"))
    }

    @Test
    fun aBotHearsThatTheTaxIsOn() {
        exchange()
        val field = ExchangeService::class.java.getDeclaredField("grandExchange").apply { isAccessible = true }
        (field.get(server.service) as GrandExchange).taxPercent = 2
        assertTrue(get("/api/exchange/bots/seller_bot").get("taxOn").asBoolean)
    }

    @Test
    fun aBotHearsOfMoreFinishedOffersThanAreListed() {
        exchange()
        fun end(offer: Long) {
            val time = dashboard.now.toEpochMilli()
            dashboard.insights.exchangeHistory.add(
                OfferRecord(time, offer, "seller_bot", false, LOGS, 1, 1, 100, 100, 0, time, OfferRecord.FILLED))
        }
        fun listed() = get("/api/exchange/bots/seller_bot").let {
            it.list("finished").size() to it.get("moreFinished").asBoolean
        }
        for (offer in 1L..100) end(offer)
        assertEquals(100 to false, listed())
        end(101)
        assertEquals(100 to true, listed())
    }

    @Test
    fun aBotHasItsProfitAndSlots() {
        exchange()
        // Bought for 50 and 60, sold 15 for 80: the oldest first, so 10 x 30 + 5 x 20.
        for (price in listOf(50, 60)) {
            place("seller_bot", SELL, LOGS, 10, price)
            place("buyer_bot", BUY, LOGS, 10, price)
        }
        place("seller_bot", BUY, LOGS, 15, 80)
        place("buyer_bot", SELL, LOGS, 15, 80)
        place("buyer_bot", SELL, FEATHER, 6, 40)

        val bot = get("/api/exchange/bots/buyer_bot")
        assertFalse(bot.get("taxOn").asBoolean)
        assertFalse(bot.get("moreFinished").asBoolean)
        assertEquals(15, bot.list("items").objects().single().number("resold"))
        assertEquals(400, bot.number("profit"))
        assertEquals(1_100, bot.number("spent"))
        assertEquals(1_200, bot.number("earned"))
        val offers = bot.list("offers").objects()
        assertEquals(server.service.offersOf("buyer_bot").map { it.slot.toLong() }.sorted(),
            offers.map { it.number("slot") })
        assertEquals(1_100 + 0L, bot.list("items").objects().single().number("spent"))
        val trader = get("/api/exchange").list("traders").objects().first { it.get("username").asString == "buyer_bot" }
        assertEquals(400, trader.number("profit"))
    }
}
