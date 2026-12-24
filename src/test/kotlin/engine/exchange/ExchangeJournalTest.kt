package engine.exchange

import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import com.google.gson.JsonParser
import io.luna.game.model.item.Item
import io.luna.game.model.mob.PlayerCredentials
import io.luna.game.model.mob.bot.Bot
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * The server dies after every step of placing and of collecting, and each item is there once afterwards.
 *
 * @author cbartram
 */
internal class ExchangeJournalTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun items() = Items.initialize()

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()

        /** Every crash point with every turn of the in between event and of the two writers, see build.gradle.kts. */
        private val LONG = System.getProperty("exchange.longTests") == "true"
    }

    @TempDir
    lateinit var folder: Path

    private var folders = 0

    private fun server() = ExchangeWorld(folder.resolve("${folders++}"))

    private enum class Action { PLACE_BUY, PLACE_SELL, COLLECT_INVENTORY, COLLECT_BANK }

    private enum class Between { NOTHING, LOGOUT, TRADE, AUTOSAVE, FILL, SECOND_ACTION }

    private enum class Fault { NONE, JOURNAL, SAVES, LOG }

    private fun ExchangeWorld.offer(bot: Bot, type: OfferType, item: Int, quantity: Int, price: Int) {
        val session = service.open(bot)
        session.setUp(type)
        session.itemId = item
        session.quantity = quantity
        session.price = price
        assertTrue(session.confirm() is ExchangeResult.Placed)
    }

    /** Three players, with offers of which one has traded, all on the disk. */
    private fun prepared(): ExchangeWorld {
        val server = server()
        val alice = server.create("alice", listOf(Item(COINS, 600), Item(LOGS_NOTE, 20)),
            listOf(Item(COINS, 5000), Item(FEATHER, 100)))
        val bob = server.create("bob", listOf(Item(LOGS_NOTE, 50), Item(COINS, 1000)))
        server.create("carol", listOf(Item(FEATHER, 500), Item(COINS, 2000)))
        server.offer(bob, SELL, LOGS, 10, 90)
        server.offer(alice, BUY, LOGS, 8, 100)
        server.settle()
        return server
    }

    private fun act(server: ExchangeWorld, action: Action) {
        val alice = server.online.getValue("alice")
        when (action) {
            Action.PLACE_BUY -> server.offer(alice, BUY, LOGS, 5, 300)
            Action.PLACE_SELL -> server.offer(alice, SELL, LOGS, 15, 500)
            Action.COLLECT_INVENTORY, Action.COLLECT_BANK -> assertTrue(server.service.open(alice)
                .collect(0, toBank = action == Action.COLLECT_BANK) is ExchangeResult.Collected)
        }
    }

    private fun between(server: ExchangeWorld, between: Between) {
        when (between) {
            Between.NOTHING -> Unit
            Between.LOGOUT -> server.logout("alice")
            Between.TRADE -> assertTrue(server.trade("alice", "carol", Item(COINS, 1).takeIf {
                server.held(server.online.getValue("alice").inventory, COINS) > 0
            }, Item(FEATHER, 100)))
            Between.AUTOSAVE -> server.autosave("alice")
            // Another player's offer trades with what was just placed.
            Between.FILL -> {
                val carol = server.online.getValue("carol")
                server.offer(carol, BUY, LOGS, 2, 800)
            }
            Between.SECOND_ACTION -> server.offer(server.online.getValue("alice"), BUY, FEATHER, 10, 3)
        }
    }

    /** Does one piece of work of another thread, and says if there was one. */
    private fun ExchangeWorld.step(exchangeFirst: Boolean): Boolean =
        if (exchangeFirst) store.writeNext() || worker.step() else worker.step() || store.writeNext()

    private fun run(action: Action, between: Between, fault: Fault, after: Int, crashAt: Int,
                    exchangeFirst: Boolean): Boolean {
        val server = prepared()
        val totals = server.totals()
        when (fault) {
            Fault.NONE -> Unit
            Fault.JOURNAL -> server.breakJournal(true)
            Fault.SAVES -> server.saves.broken = true
            Fault.LOG -> {
                server.disk.failAt = server.disk.writes
                server.disk.failure = FakeDisk.Failure.HALF
            }
        }
        act(server, action)
        var steps = 0
        var more = true
        var happened = false
        while (steps < crashAt && more) {
            if (steps == after) {
                between(server, between)
                happened = true
            }
            more = server.step(exchangeFirst)
            steps++
        }
        // Also when the work ran out, or the crash comes, before its turn.
        if (!happened) between(server, between)
        val where = "$action, $between after $after, $fault, crash after $steps, exchangeFirst $exchangeFirst"
        // The save of an account that left may not be written yet, so only the restart can count it.
        if (between != Between.LOGOUT) assertEquals(totals, server.totals(), "running: $where")

        server.crash()
        assertEquals(totals, server.totals(), "after the crash: $where")
        // The journal has given up all that the exchange has, and a second start finds the same.
        assertFalse(Files.exists(server.journalFile) && "\"exchange\"" in Files.readString(server.journalFile), where)
        server.crash()
        assertEquals(totals, server.totals(), "after a second start: $where")
        return more
    }

    @Test
    fun everyStepOfPlacingAndCollecting() {
        var runs = 0
        var combination = 0
        for (action in Action.entries) {
            for (between in Between.entries) {
                // Each fault with the events that change what the journal holds, and every event without one.
                val faults = if (between == Between.NOTHING || between == Between.TRADE || between == Between.LOGOUT) {
                    Fault.entries
                } else {
                    listOf(Fault.NONE)
                }
                for (fault in faults) {
                    // The turn of the event and which writer goes first. A short run takes one, a different one each time.
                    val turns = (0..2).flatMap { after -> listOf(after to false, after to true) }
                    val taken = if (LONG) turns else listOf(turns[combination++ % turns.size])
                    for ((after, exchangeFirst) in taken) {
                        var crashAt = after
                        while (run(action, between, fault, after, crashAt, exchangeFirst) && crashAt < 40) crashAt++
                        runs += crashAt - after + 1
                    }
                }
            }
        }
        assertTrue(runs > if (LONG) 1000 else 150, "$runs")
    }

    @Test
    fun aPlacingThatOnlyTheJournalHasIsAppliedOnce() {
        val server = prepared()
        val totals = server.totals()
        act(server, Action.PLACE_BUY)
        // The journal and the save are written, the log is not.
        while (server.worker.step()) Unit
        val journal = Files.readString(server.journalFile)
        assertTrue("\"exchange\"" in journal)
        assertEquals(1, server.service.offersOf("alice").count { it.price == 300 })
        assertFalse("\"price\":300" in server.disk.text(ExchangeStore.LOG))

        server.crash()
        assertEquals(totals, server.totals())
        assertEquals(1, server.service.offersOf("alice").count { it.price == 300 })

        // The same journal once more, as if it could not be cleared.
        Files.writeString(server.journalFile, journal.replace(Regex("\"players\":\\{.*},\"exchange\""),
            "\"players\":{\"!exchange\":{}},\"exchange\""))
        server.crash()
        assertEquals(1, server.service.offersOf("alice").count { it.price == 300 })
        assertEquals(totals, server.totals())
    }

    @Test
    fun changesStayInTheJournalUntilTheLogHasThem() {
        val server = prepared()
        val totals = server.totals()
        act(server, Action.PLACE_BUY)
        while (server.worker.step()) Unit
        // A newer save of the account takes the place of the one that went with the change.
        server.persistence.journalLogout(server.snapshot("alice", server.online.getValue("alice")))
        server.saves.broken = true
        server.persistence.retryJournalAsync()
        while (server.worker.step()) Unit
        assertTrue("\"exchange\"" in Files.readString(server.journalFile))

        // The recovery fails as long as the exchange cannot write, and nothing is lost by it.
        server.disk.broken = true
        server.saves.broken = false
        assertThrows(Exception::class.java) { server.boot() }
        assertTrue("\"exchange\"" in Files.readString(server.journalFile))
        server.crash()
        assertEquals(totals, server.totals())
    }

    private fun journal(server: ExchangeWorld) =
        if (Files.exists(server.journalFile)) Files.readString(server.journalFile) else ""

    /** What a server from before the exchange's changes does with the names in the journal. */
    private fun oldServerReads(text: String) {
        val players = JsonParser.parseString(text).asJsonObject.getAsJsonObject("players")
        if (players.isEmpty) return
        for (entry in players.entrySet()) {
            val username = entry.key
            check(username == PlayerCredentials.canonicalUsername(username).orElse(null)) {
                "Invalid recovery account name."
            }
        }
    }

    @Test
    fun anOlderServerRefusesAJournalThatHasChanges() {
        val server = prepared()
        act(server, Action.PLACE_BUY)
        // With the save beside the change, and with the change alone, as after the save was written.
        server.saves.broken = true
        while (server.worker.step()) Unit
        assertTrue("\"alice\"" in journal(server))
        assertThrows(IllegalStateException::class.java) { oldServerReads(journal(server)) }
        server.saves.broken = false
        server.persistence.retryJournalAsync()
        while (server.worker.step()) Unit
        assertTrue("\"players\":{\"!exchange\":{}},\"exchange\":[" in journal(server), journal(server))
        assertThrows(IllegalStateException::class.java) { oldServerReads(journal(server)) }

        // Once the changes are gone, the old server takes the file again.
        while (server.store.writeNext()) continue
        while (server.worker.step()) Unit
        oldServerReads(journal(server))
    }

    @Test
    fun closingTheExchangeLetsTheJournalDropWhatTheLogHas() {
        val server = prepared()
        act(server, Action.PLACE_BUY)
        while (server.worker.step()) Unit
        server.service.close()
        server.persistence.flushJournal()
        assertEquals("{\"serializer\":\"engine.exchange.FileSaves\",\"players\":{}}", journal(server))
    }

    private enum class Point { BEFORE_SAVE, AFTER_SAVE }

    /** Dies when the save of an account is about to be written, or just was. */
    private fun ExchangeWorld.dieAtSave(name: String, point: Point, first: () -> Unit = {}) {
        saves.onSave = { username, written ->
            if (username == name && written == (point == Point.AFTER_SAVE)) {
                first()
                throw Death()
            }
        }
    }

    /** The offers of everybody, without what trading again after a restart may change. */
    private fun ExchangeWorld.placings() =
        service.offers().map { "${it.id} ${it.account} ${it.type} ${it.quantity} at ${it.price}" }

    @Test
    fun aDeathBetweenTheJournalTheSaveAndTheClearingOfItsEntry() {
        for (action in Action.entries) {
            for (point in Point.entries) {
                for (logFirst in listOf(false, true)) {
                    val where = "$action, $point, logFirst $logFirst"
                    val server = prepared()
                    val totals = server.totals()
                    act(server, action)
                    val offers = server.placings()
                    server.dieAtSave("alice", point) {
                        if (logFirst) while (server.store.writeNext()) continue
                    }
                    assertThrows(Death::class.java, { server.worker.step() }, where)
                    assertTrue("\"alice\"" in journal(server) && "\"exchange\":[" in journal(server), where)

                    server.crash()
                    assertEquals(totals, server.totals(), where)
                    assertEquals(offers, server.placings(), where)
                    assertFalse("exchange\":" in journal(server), where)
                    server.crash()
                    assertEquals(totals, server.totals(), where)
                }
            }
        }
    }

    private enum class Dies { IN_THE_LOG, AFTER_THE_LOG, BEFORE_A_SAVE, AFTER_A_SAVE, BEFORE_THE_NEXT, AFTER_THE_NEXT }

    @Test
    fun aDeathInTheMiddleOfTheRecovery() {
        for (collecting in listOf(false, true)) {
            for (dies in Dies.entries) {
                val where = "$dies, collecting $collecting"
                val server = prepared()
                val totals = server.totals()
                server.saves.broken = true
                // Two accounts with a change and a save that only the journal has.
                if (collecting) {
                    for (name in listOf("alice", "bob")) {
                        val session = server.service.open(server.online.getValue(name))
                        assertTrue(session.collect(0) is ExchangeResult.Collected, where)
                    }
                } else {
                    act(server, Action.PLACE_BUY)
                    server.offer(server.online.getValue("bob"), SELL, LOGS, 5, 700)
                }
                val offers = server.placings()
                while (server.worker.step()) Unit

                assertThrows(Death::class.java, {
                    server.crash {
                        when (dies) {
                            Dies.IN_THE_LOG -> server.dieAtAppend = false
                            Dies.AFTER_THE_LOG -> server.dieAtAppend = true
                            Dies.BEFORE_A_SAVE -> server.dieAtSave("alice", Point.BEFORE_SAVE)
                            Dies.AFTER_A_SAVE -> server.dieAtSave("alice", Point.AFTER_SAVE)
                            Dies.BEFORE_THE_NEXT -> server.dieAtSave("bob", Point.BEFORE_SAVE)
                            Dies.AFTER_THE_NEXT -> server.dieAtSave("bob", Point.AFTER_SAVE)
                        }
                    }
                }, where)

                server.crash()
                assertEquals(totals, server.totals(), where)
                assertEquals(offers, server.placings(), where)
                assertFalse("exchange\":" in journal(server), where)
                server.crash()
                assertEquals(totals, server.totals(), where)
                assertEquals(offers, server.placings(), where)
            }
        }
    }

    @Test
    fun aLogThatFailsForALongTimeAndADeathInBetween() {
        for (action in Action.entries) {
            for (heals in listOf(false, true)) {
                val where = "$action, heals $heals"
                val server = prepared()
                val totals = server.totals()
                server.disk.broken = true
                act(server, action)
                val offers = server.placings()
                server.settle()

                // The server runs on for an hour with a closed exchange.
                repeat(60) {
                    server.now += 60_000
                    server.settle()
                }
                val alice = server.online.getValue("alice")
                val session = server.service.open(alice)
                session.setUp(SELL)
                session.itemId = LOGS
                session.quantity = 1
                session.price = 5
                assertEquals(ExchangeResult.Refused(ExchangeRefusal.UNAVAILABLE), session.confirm(), where)
                assertTrue(server.trade("alice", "carol", null, Item(FEATHER, 50)), where)
                server.logout("alice")
                server.settle()
                assertTrue("\"exchange\":[" in journal(server), where)

                if (heals) {
                    server.disk.broken = false
                    server.settle()
                    server.settle()
                    assertFalse("exchange\":" in journal(server), where)
                }
                server.crash()
                assertEquals(totals, server.totals(), where)
                assertEquals(offers, server.placings(), where)
                server.crash()
                assertEquals(totals, server.totals(), where)
            }
        }
    }

    /** The writer thread writes when it likes, so the test waits for what has to come of it. */
    private fun ExchangeWorld.await(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (true) {
            while (worker.step()) Unit
            if (done()) return
            check(System.nanoTime() < end) { "Never $what." }
            Thread.sleep(5)
        }
    }

    @Test
    fun withTheWriterThreadAndARealFolder() {
        val server = ExchangeWorld(folder.resolve("threaded"), threaded = true)
        val alice = server.create("alice", listOf(Item(COINS, 600)), listOf(Item(COINS, 5000)))
        val bob = server.create("bob", listOf(Item(LOGS_NOTE, 50)))
        val totals = server.totals()
        server.offer(bob, SELL, LOGS, 10, 90)
        server.offer(alice, BUY, LOGS, 8, 100)
        server.await("forgot the placings") {
            server.service.offers().all { server.service.isSaved(it.id) } && "exchange\":" !in journal(server)
        }
        assertEquals(totals, server.totals())

        assertTrue(server.service.open(alice).collect(0) is ExchangeResult.Collected)
        // The journal is written and the writer thread has the change, or not yet.
        while (server.worker.step()) Unit
        server.crash()
        assertEquals(totals, server.totals())
        assertEquals(listOf("bob"), server.service.offers().map { it.account })
        server.service.close()
    }

    @Test
    fun aJournalWithoutChangesLooksAsBeforeAndOneFromBeforeStillLoads() {
        val server = prepared()
        server.saves.broken = true
        server.persistence.journalLogout(server.snapshot("bob", server.online.getValue("bob")))
        server.persistence.retryJournalAsync()
        while (server.worker.step()) Unit
        val journal = Files.readString(server.journalFile)
        assertTrue(journal.startsWith("{\"serializer\":\"engine.exchange.FileSaves\",\"players\":{\"bob\":"), journal)
        assertFalse("exchange\":" in journal)
        assertEquals(setOf("serializer", "players"), JsonParser.parseString(journal).asJsonObject.keySet())
        oldServerReads(journal)

        server.crash()
        assertEquals("{\"serializer\":\"engine.exchange.FileSaves\",\"players\":{}}",
            Files.readString(server.journalFile))
    }
}
