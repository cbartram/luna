package engine.exchange

import api.predef.world
import engine.exchange.ExchangeFixtures.exchange
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import engine.ButtonScripts
import engine.bot.coordinator.skill.ScriptFixtures
import io.luna.game.event.impl.LoginEvent
import io.luna.game.event.impl.LogoutEvent
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.economy.ExchangeFill
import io.luna.game.model.item.economy.WorldEconomy
import io.luna.game.model.mob.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.`when`
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verifyNoMoreInteractions
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import java.util.concurrent.TimeUnit
import java.util.function.LongSupplier

/**
 * What happens to the exchange when the server starts, runs and stops.
 *
 * @author cbartram
 */
internal class ExchangeServiceTest {

    private var now = 1_000L

    private val disk = FakeDisk()

    /** A service with what it is made of, which nothing outside of a test can get at. */
    private class Server(val service: ExchangeService, val grandExchange: GrandExchange, val store: ExchangeStore)

    private fun start(gone: Set<String> = emptySet(), pauseDays: Int = 7, listed: (Int) -> Boolean = { true },
                      definition: (Int) -> ItemExchangeDefinition? = { null }): Server {
        val exchange = exchange({ now }, definition, pauseDays, listed)
        val store = ExchangeStore(exchange, disk, threaded = false)
        store.load()
        val service = ExchangeService(exchange, store, { now }, { gone.intersect(it) })
        service.start()
        return Server(service, exchange, store)
    }

    private fun Server.write() {
        while (store.writeNext()) continue
    }

    /** Places offers and then loses the trades that they caused, as a crash in the middle of an append does. */
    private fun placeWithoutTrades(place: GrandExchange.() -> Unit) {
        val server = start()
        server.grandExchange.place()
        server.write()
        disk.put(ExchangeStore.LOG, disk.text(ExchangeStore.LOG).lines()
            .takeWhile { "\"traded\"" !in it }.joinToString("") { "$it\n" })
    }

    @Test
    fun anEmptyExchangeWritesNothing() {
        val server = start()
        server.service.loggedOut("somebody")
        server.service.loggedIn("somebody")
        server.service.tick()
        server.service.close()

        assertTrue(disk.files.isEmpty())
    }

    @Test
    fun aTradeReachesThePricesOnceItIsSavedAndNotAgainAfterARestart() {
        val economy = mock(WorldEconomy::class.java)
        val server = start()
        server.service.addSavedListener { ExchangePrices.heard(economy, it) }
        server.grandExchange.place("seller", SELL, 0, 5, 10)
        server.grandExchange.place("buyer", BUY, 0, 5, 12)
        server.service.tick()
        verifyNoInteractions(economy)

        server.write()
        server.service.tick()
        verify(economy).addExchangeTrade(ExchangeFill(0, 5, 10, "buyer", "seller", 2, 1, false, false, now))

        val next = start()
        next.service.addSavedListener { ExchangePrices.heard(economy, it) }
        next.write()
        next.service.tick()
        verifyNoMoreInteractions(economy)
    }

    @Test
    fun aTradeThatACrashUndidReachesThePricesOnceWhenItIsMadeAgain() {
        val economy = mock(WorldEconomy::class.java)
        placeWithoutTrades {
            place("seller", SELL, 0, 5, 10)
            place("buyer", BUY, 0, 5, 12)
        }

        repeat(2) {
            val server = start()
            server.service.addSavedListener { ExchangePrices.heard(economy, it) }
            server.write()
            server.service.tick()
        }

        verify(economy).addExchangeTrade(ExchangeFill(0, 5, 10, "buyer", "seller", 2, 1, false, false, now))
        verifyNoMoreInteractions(economy)
    }

    @Test
    fun accountsThatWereOnlineAreLoggedOutFromTheStart() {
        val server = start()
        server.grandExchange.place("seller", SELL, 0, 5, 10)
        server.write()

        now += TimeUnit.DAYS.toMillis(30)
        val next = start()
        next.write()

        assertEquals(mapOf("seller" to now), next.grandExchange.state().away)
        now += TimeUnit.DAYS.toMillis(7)
        assertTrue(next.grandExchange.isPaused("seller"))
    }

    @Test
    fun offersLeftCrossingMeetByPriceOverAllAccountsAndTheResultIsSaved() {
        placeWithoutTrades {
            place("low", BUY, 0, 5, 20)
            place("high", BUY, 0, 5, 30)
            // The sale would trade with the highest buyer at once, so the trade is what the crash takes.
            place("seller", SELL, 0, 5, 10)
        }
        // Without the trade, the other buyer must not be the one to get the items.
        val server = start()
        server.write()

        assertEquals(5, server.grandExchange.offersOf("high").single().filled)
        assertEquals(0, server.grandExchange.offersOf("low").single().filled)
        server.service.close()
        assertEquals(5, start().grandExchange.offersOf("high").single().filled)
    }

    @Test
    fun aLongerPauseSettingLetsPausedOffersTradeAtTheStart() {
        val server = start(pauseDays = 1)
        server.grandExchange.place("seller", SELL, 0, 5, 10)
        server.service.loggedOut("seller")
        now += TimeUnit.DAYS.toMillis(2)
        server.grandExchange.place("buyer", BUY, 0, 5, 10)
        server.service.close()

        assertEquals(0, start(pauseDays = 1).grandExchange.offersOf("buyer").single().filled)
        assertEquals(5, start(pauseDays = 7).grandExchange.offersOf("buyer").single().filled)
    }

    @Test
    fun anOfferOfAnItemThatLeftTheListKeepsItsPlaceAndCanBeAborted() {
        placeWithoutTrades {
            place("seller", SELL, 0, 5, 10)
            place("buyer", BUY, 0, 5, 10)
        }
        val server = start(listed = { false })
        server.write()

        val offer = server.grandExchange.offersOf("seller").single()
        assertEquals(5, offer.heldItems)
        assertTrue(server.grandExchange.abort("seller", offer.id))
    }

    @Test
    fun aChangedBuyLimitCountsWhatWasAlreadyBought() {
        fun limit(limit: Int): (Int) -> ItemExchangeDefinition? =
            { ItemExchangeDefinition(it, limit, Optional.empty(), false) }

        val server = start(definition = limit(3))
        server.grandExchange.place("seller", SELL, 0, 10, 10)
        server.grandExchange.place("buyer", BUY, 0, 10, 10)
        server.service.close()

        assertEquals(3, start(definition = limit(3)).grandExchange.offersOf("buyer").single().filled)
        val raised = start(definition = limit(5))
        assertEquals(5, raised.grandExchange.offersOf("buyer").single().filled)
        raised.service.close()
        assertEquals(0, start(definition = limit(2)).grandExchange.leftToBuy("buyer", 0))
    }

    @Test
    fun offersOfAccountsThatSeemGoneWaitAndComeBack() {
        val server = start()
        server.grandExchange.place("gone", SELL, 0, 5, 10)
        server.service.close()

        val parked = start(gone = setOf("gone"))
        parked.grandExchange.place("buyer", BUY, 0, 2, 10)
        assertEquals(5, parked.grandExchange.offersOf("gone").single().heldItems)
        parked.service.close()

        // Still there after a start that could not find it, and it trades once the account logs in.
        val again = start(gone = setOf("gone"))
        assertEquals(0, again.grandExchange.offersOf("buyer").single().filled)
        again.service.loggedIn("gone")
        assertEquals(2, again.grandExchange.offersOf("buyer").single().filled)
        again.service.close()

        // A save that is back at a later start does the same.
        val server2 = start(gone = setOf("gone"))
        server2.grandExchange.place("other", BUY, 0, 1, 10)
        server2.service.close()
        assertEquals(1, start().grandExchange.offersOf("other").single().filled)
    }

    @Test
    fun whatIsWrittenWhileStoppingIsStillToldToTheListeners() {
        val server = start()
        val heard = ArrayList<ExchangeEvent>()
        server.service.addSavedListener { heard += it }
        server.service.place("seller", SELL, 0, 5, 10).release()
        server.service.place("buyer", BUY, 0, 5, 10).release()

        server.service.close()

        assertEquals(1, heard.count { it is ExchangeEvent.Traded })
    }

    @Test
    fun wrongSettingsOnlyStopAServerThatNeedsTheExchange() {
        val clock = LongSupplier { 0L }
        fun create(enabled: Boolean) =
            ExchangeService.create(ExchangeSettings(enabled = enabled, slots = 0), disk, clock)

        assertNull(create(enabled = false))
        assertThrows(IllegalArgumentException::class.java) { create(enabled = true) }
        disk.put(ExchangeStore.STATE, "{}")
        assertThrows(IllegalArgumentException::class.java) { create(enabled = false) }
    }

    @Test
    fun aChangeOfAJournalIsRefusedOnceTheExchangeHasStarted() {
        val server = start()
        val placed = server.service.place("seller", SELL, 0, 5, 10)
        placed.release()
        server.write()

        val again = start()
        assertThrows(IllegalStateException::class.java) { again.service.applyJournaled(placed.changes.single()) }
        assertEquals(1, again.service.offers().size)
    }

    @Test
    fun theScriptTellsTheExchangeWhoLogsInAndOut() {
        ScriptFixtures.initialize()
        val script = ButtonScripts.loadScript("engine.exchange.KeepExchange")
        val player = mock(Player::class.java)
        `when`(player.username).thenReturn("somebody")
        val service = mock(ExchangeService::class.java)
        doReturn(service).`when`(world).exchange
        try {
            script.post(LoginEvent(player))
            script.post(LogoutEvent(player))

            verify(service).loggedIn("somebody")
            verify(service).loggedOut("somebody")
        } finally {
            doReturn(null).`when`(world).exchange
        }
    }

    @Test
    fun historyAndSavedEventsComeOnlyOnceTheChangeIsOnTheDisk() {
        val server = start()
        val heard = ArrayList<ExchangeEvent>()
        server.service.addSavedListener { heard += it }
        server.grandExchange.place("seller", SELL, 0, 5, 10)
        server.grandExchange.place("buyer", BUY, 0, 5, 10)
        server.service.tick()

        assertTrue(heard.isEmpty())
        assertTrue(server.service.history("buyer").isEmpty())

        server.write()
        server.service.tick()

        assertEquals(3, heard.size)
        assertEquals(5, server.service.history("buyer").single().offer.filled)
    }

    @Test
    fun whatWasLeftCrossingByAFailingDiskTradesOnceItWorksAgain() {
        val server = start()
        server.grandExchange.place("seller", SELL, 0, 5, 10)
        server.service.loggedOut("seller")
        now += TimeUnit.DAYS.toMillis(8)
        server.grandExchange.place("buyer", BUY, 0, 5, 10)
        server.write()
        disk.broken = true
        server.grandExchange.place("other", BUY, 0, 1, 1)
        server.write()
        // The seller comes back while nothing can be written, so the two offers are left standing.
        server.service.loggedIn("seller")
        server.service.tick()
        assertEquals(0, server.grandExchange.offersOf("buyer").single().filled)

        disk.broken = false
        server.write()
        server.service.tick()

        assertEquals(5, server.grandExchange.offersOf("buyer").single().filled)
    }

    @Test
    fun onlyAccountsWithoutASaveAndNoBotSeemGone(@TempDir temp: Path) {
        val players = Files.createDirectory(temp.resolve("players"))
        val bots = Files.createDirectory(temp.resolve("bots"))
        Files.writeString(players.resolve("a player.json"), "{}")
        Files.writeString(bots.resolve("saved bot.json"), "{}")
        val accounts = setOf("a player", "saved bot", "online bot", "gone")
        fun missing(of: Set<String>, folders: List<Path> = listOf(players, bots)) =
            ExchangeService.missingAccounts(of, folders) { it == "online bot" }

        assertEquals(setOf("gone"), missing(accounts))
        // None are named when the saves cannot be listed.
        assertTrue(missing(accounts, listOf(players, temp.resolve("nowhere"))).isEmpty())
    }
}
