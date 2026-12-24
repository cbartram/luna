package engine.exchange

import engine.exchange.ExchangeFixtures.assertSame
import engine.exchange.ExchangeFixtures.exchange
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Runs random changes, then reads the files back: whole, cut off after every line and every byte, and after the process
 * died at every write. What is read has to be what the exchange held after some change, never less than what it had
 * said was saved.
 *
 * @author cbartram
 */
internal class ExchangeCrashTest {

    @Test
    fun thousandsOfRandomChangesAreReadBack() {
        for ((seed, compactAfter) in listOf(1 to 1_000_000, 377 to 250, 66_000 to 17)) {
            val run = Run(seed, FakeDisk(), compactAfter)
            run.steps(6000)
            assertTrue(run.changes > 4000, "seed $seed made only ${run.changes} changes")
            assertTrue(run.exchange.state().history.size > 100 && run.exchange.state().limits.isNotEmpty())
            val read = run.read(run.disk)
            assertSame(run.mirror.view(), read.first, "seed $seed")
            assertEquals(run.changes.toLong(), read.second.lastNumber, "seed $seed")
            for (account in run.accounts) {
                assertEquals(run.exchange.historyOf(account), read.first.historyOf(account))
                for (item in 0 until ExchangeFixtures.ITEMS) {
                    assertEquals(run.exchange.leftToBuy(account, item), read.first.leftToBuy(account, item))
                }
            }
        }
    }

    @Test
    fun theLogCutAfterEveryLineGivesTheStateAfterThatChange() {
        val run = Run(2, FakeDisk(), 1_000_000, keepViews = true)
        run.steps(2500)
        val lines = run.disk.text(ExchangeStore.LOG).split('\n').dropLast(1)
        assertEquals(run.changes + 1, lines.size)
        assertTrue(run.changes > 1500)
        val log = StringBuilder()
        lines.forEachIndexed { index, line ->
            log.append(line).append('\n')
            val disk = FakeDisk().apply { put(ExchangeStore.LOG, log.toString()) }
            assertSame(run.views[index], run.read(disk).first, "after change $index")
        }
    }

    @Test
    fun theLogAfterAStateCutAfterEveryLineGivesTheStateAfterThatChange() {
        val run = Run(3, FakeDisk(), 400, keepViews = true)
        run.steps(1500)
        val state = run.disk.files.getValue(ExchangeStore.STATE)
        val lines = run.disk.text(ExchangeStore.LOG).split('\n').dropLast(1)
        val after = (ExchangeCodec.decode(lines.first()) as ExchangeCodec.Line.Header).after.toInt()
        assertTrue(after > 0 && lines.size > 10)
        for (count in 0..lines.size) {
            val disk = FakeDisk().apply {
                files[ExchangeStore.STATE] = state
                put(ExchangeStore.LOG, lines.take(count).joinToString("") { "$it\n" })
            }
            assertSame(run.views[after + maxOf(0, count - 1)], run.read(disk).first, "$count lines")
        }
    }

    @Test
    fun aLineCutAtAnyByteIsDroppedAndCutFromTheFile() {
        val run = Run(4, FakeDisk(), 1_000_000, keepViews = true)
        run.steps(60)
        val bytes = run.disk.files.getValue(ExchangeStore.LOG)
        for (length in 0..bytes.size) {
            val disk = FakeDisk().apply { files[ExchangeStore.LOG] = bytes.copyOf(length) }
            val whole = bytes.copyOf(length).count { it == '\n'.code.toByte() }
            val read = run.read(disk)
            assertSame(run.views[maxOf(0, whole - 1)], read.first, "$length bytes")
            assertTrue(disk.files.getValue(ExchangeStore.LOG).let { it.isEmpty() || it.last() == '\n'.code.toByte() })

            // What is added now must not land on the cut line, so the start after the next one works too.
            read.first.place("new", SELL, 0, 1, 1_000)
            while (read.second.writeNext()) continue
            run.read(disk)
        }
    }

    @Test
    fun aProcessThatDiesAtAnyWriteLosesNothingThatWasSaved() {
        val writes = Run(5, FakeDisk(), 7).also { it.steps(150) }.disk.writes
        assertTrue(writes > 100, "$writes writes")
        for (failure in FakeDisk.Failure.entries) {
            for (at in 0 until writes) {
                val disk = FakeDisk().apply {
                    failAt = at
                    this.failure = failure
                    dies = true
                }
                val run = Run(5, disk, 7, keepViews = true)
                run.steps(150)
                val where = "$failure at write $at"
                // The process dies alone, or the power goes and what was not forced goes with it.
                for (left in listOf(disk.copy(), disk.afterPowerCut())) {
                    val (read, store) = run.read(left)
                    val number = store.lastNumber.toInt()
                    assertTrue(number >= run.saved, "$where: $number read, ${run.saved} were saved")
                    assertSame(run.views[number], read, where)
                    assertTrue(left.files.keys.none { it.endsWith(".tmp") }, where)
                }
            }
        }
    }

    @Test
    fun aProcessThatDiesDuringTheStartItselfEndsUpTheSame() {
        // A log with a state before it, offers left crossing by lost trades, a cut off line and an unfinished file.
        val disk = FakeDisk()
        val before = exchange({ 0L })
        val store = ExchangeStore(before, disk, threaded = false)
        store.load()
        before.place("first", BUY, 0, 5, 20)
        while (store.writeNext()) continue
        store.snapshot()
        while (store.writeNext()) continue
        before.place("second", BUY, 0, 5, 30)
        before.place("third", BUY, 1, 40, 25)
        before.place("seller", SELL, 0, 8, 10)
        while (store.writeNext()) continue
        val lines = disk.text(ExchangeStore.LOG).split('\n')
        val kept = lines.takeWhile { "\"limit_started\"" !in it }
        assertTrue(kept.size in 3 until lines.size - 1)
        disk.put(ExchangeStore.LOG, kept.joinToString("") { "$it\n" } + "{\"v\":1,\"n\":99")
        disk.put("${ExchangeStore.STATE}.5.tmp", "{")

        fun start(on: FakeDisk): GrandExchange {
            val exchange = exchange({ 0L })
            val again = ExchangeStore(exchange, on, threaded = false)
            again.load()
            val service = ExchangeService(exchange, again, { 0L }) { emptySet() }
            service.start()
            while (again.writeNext()) continue
            return exchange
        }

        val whole = disk.copy()
        val expected = ExchangeFixtures.view(start(whole))
        assertTrue(expected.offers.any { it.account == "second" && it.filled == 5 })
        assertTrue(whole.writes >= 4)
        for (failure in FakeDisk.Failure.entries) {
            for (at in 0 until whole.writes) {
                val dying = disk.copy().apply {
                    failAt = at
                    this.failure = failure
                    dies = true
                }
                runCatching { start(dying) }
                for (left in listOf(dying.copy(), dying.afterPowerCut())) {
                    assertSame(expected, start(left), "$failure at write $at of the start")
                    assertSame(expected, start(left), "the start after that, $failure at write $at")
                }
            }
        }
    }

    @Test
    fun crashesBetweenHoldingAndJournalLoseAndDoubleNothing() {
        for (seed in 1..4) {
            JournalRun(seed).run(4000)
        }
    }

    @Test
    fun aDiskThatFailsNowAndThenLosesNothing() {
        val writes = Run(6, FakeDisk(), 11).also { it.steps(300) }.disk.writes
        for (failure in FakeDisk.Failure.entries) {
            for (at in 0 until writes step 3) {
                val disk = FakeDisk().apply {
                    failAt = at
                    this.failure = failure
                }
                val run = Run(6, disk, 11)
                run.steps(300)
                while (run.store.writeNext()) continue
                assertSame(run.mirror.view(), run.read(disk).first, "$failure at write $at")
            }
        }
    }

    private class Run(seed: Int, val disk: FakeDisk, compactAfter: Int, private val keepViews: Boolean = false) {

        private val random = Random(seed)

        private var now = 0L

        val accounts = (0 until 12).map { "bot $it" }

        val exchange = exchange({ now })

        val store = ExchangeStore(exchange, disk, threaded = false, compactAfter = compactAfter)

        val mirror = Mirror()

        var changes = 0
            private set

        /** How many changes the store has said are on the disk. */
        var saved = 0
            private set

        /** What the exchange held after each change, the first before any. */
        val views = ArrayList<ExchangeState>()

        init {
            store.load()
            views += mirror.view()
            exchange.addUnsavedListener {
                mirror.onEvent(it)
                changes++
                if (keepViews) views += mirror.view()
            }
        }

        fun read(disk: FakeDisk): Pair<GrandExchange, ExchangeStore> {
            val exchange = exchange({ now })
            val store = ExchangeStore(exchange, disk, threaded = false)
            store.load()
            // The limits of the items are filled in as at a start of the server.
            exchange.refresh()
            return exchange to store
        }

        fun steps(count: Int) {
            repeat(count) {
                operate()
                // Now and then several changes gather before they are written.
                if (random.nextInt(4) != 0) {
                    while (store.writeNext()) continue
                    if (store.wantsSnapshot) {
                        store.snapshot()
                        while (store.writeNext()) continue
                    }
                }
                saved += store.takeSaved().size
            }
            while (store.writeNext()) continue
            saved += store.takeSaved().size
        }

        private fun operate() {
            val account = accounts.random(random)
            val offers = exchange.offers()
            when (random.nextInt(20)) {
                in 0..8 -> exchange.place(account, if (random.nextBoolean()) BUY else SELL,
                    random.nextInt(ExchangeFixtures.ITEMS), 1 + random.nextInt(40), 90 + random.nextInt(20))
                9, 10 -> offers.randomOrNull(random)?.let { exchange.abort(it.account, it.id) }
                in 11..15 -> offers.filter { it.readyItems > 0 || it.readyCoins > 0 }.randomOrNull(random)?.let {
                    val all = random.nextInt(4) != 0
                    exchange.collect(it.account, it.id, if (all) it.readyItems else it.readyItems / 2,
                        if (all) it.readyCoins else it.readyCoins / 2)
                }
                16 -> exchange.loggedOut(account, now - random.nextLong(TimeUnit.DAYS.toMillis(14)))
                17 -> exchange.loggedIn(account)
                18 -> {
                    now += random.nextLong(TimeUnit.HOURS.toMillis(3))
                    exchange.renewBuyLimits()
                }
                else -> Unit
            }
        }
    }

    /**
     * Places and collects as a server does it: the change is held, goes into a journal together with the player's save,
     * and is released. The save is a count of what each player has handed in and taken back. After every crash the
     * exchange and the journal have to hold exactly that.
     */
    private class JournalRun(private val seed: Int) {

        /** What one write of the journal does: the changes and what the saves of their players say. */
        private class Pending(val held: Held<*>, val item: Int, val items: Long, val coins: Long)

        private val random = Random(seed)

        private var disk = FakeDisk()

        private lateinit var exchange: GrandExchange

        private lateinit var store: ExchangeStore

        private val pending = ArrayDeque<Pending>()

        private val journal = ArrayList<Pair<String, CompletableFuture<Unit>>>()

        private val unreleased = ArrayList<Held<*>>()

        /** By item, with coins as -1. */
        private val inside = HashMap<Int, Long>()

        private var crashes = 0

        private var applied = 0

        private fun start(left: FakeDisk) {
            disk = left
            exchange = GrandExchange(8, 7, { 0L }, { true }, { ExchangeFixtures.definition(it) })
            store = ExchangeStore(exchange, disk, threaded = false, compactAfter = 60)
            store.load()
            val entries = journal.map { it.first }
            journal.clear()
            for (change in entries) {
                if (!store.has(ExchangeCodec.decode(change).let { (it as ExchangeCodec.Line.Change).number })) applied++
                journal += change to store.applyJournaled(change)
            }
            val service = ExchangeService(exchange, store, { 0L }) { emptySet() }
            service.start()
        }

        fun run(steps: Int) {
            start(disk)
            repeat(steps) { step ->
                operate()
                // Now and then the writer and the journal fall behind.
                repeat(random.nextInt(4)) { store.writeNext() }
                if (store.wantsSnapshot) store.snapshot()
                if (random.nextInt(3) == 0) journal.removeAll { it.second.isDone }
                if (random.nextInt(60) == 0) crash("seed $seed step $step")
            }
            crash("seed $seed at the end")
            assertTrue(crashes > 30 && applied > 10, "seed $seed: $crashes crashes, $applied changes applied")
        }

        private fun crash(where: String) {
            crashes++
            pending.clear()
            unreleased.clear()
            start(if (random.nextBoolean()) disk.copy() else disk.afterPowerCut())
            check(where)
            while (store.writeNext()) continue
            // And the next start, which finds the journal entries in the log already.
            start(disk.copy())
            check("$where, started twice")
            while (store.writeNext()) continue
        }

        private fun check(where: String) {
            val found = HashMap<Int, Long>()
            for (offer in exchange.offers()) {
                found.merge(-1, offer.heldCoins + offer.readyCoins, Long::plus)
                found.merge(offer.itemId, (offer.heldItems + offer.readyItems).toLong(), Long::plus)
            }
            for (key in inside.keys + found.keys) {
                assertEquals(inside[key] ?: 0L, found[key] ?: 0L, "$where item $key")
            }
        }

        private fun operate() {
            val account = "bot ${random.nextInt(6)}"
            val offers = exchange.offers()
            when (random.nextInt(16)) {
                in 0..4 -> {
                    val type = if (random.nextBoolean()) BUY else SELL
                    val item = random.nextInt(ExchangeFixtures.ITEMS)
                    val quantity = 1 + random.nextInt(30)
                    val price = 90 + random.nextInt(20)
                    val held = store.holding { exchange.place(account, type, item, quantity, price) }
                    if (held.result is GrandExchange.PlaceResult.Placed) {
                        pending += if (type == BUY) Pending(held, item, 0, quantity.toLong() * price)
                        else Pending(held, item, quantity.toLong(), 0)
                    }
                }
                in 5..8 -> offers.filter { it.readyItems > 0 || it.readyCoins > 0 }.randomOrNull(random)?.let {
                    val held = store.holding { exchange.collect(it.account, it.id, it.readyItems, it.readyCoins) }
                    if (held.result) pending += Pending(held, it.itemId, -it.readyItems.toLong(), -it.readyCoins)
                }
                9 -> offers.randomOrNull(random)?.let { exchange.abort(it.account, it.id) }
                10 -> exchange.loggedOut(account, 0)
                11 -> exchange.loggedIn(account)
                // One write of the journal, which holds the changes in the order in which they were made.
                in 12..14 -> pending.removeFirstOrNull()?.let { write ->
                    write.held.changes.forEach { journal += it to write.held.written }
                    inside.merge(write.item, write.items, Long::plus)
                    inside.merge(-1, write.coins, Long::plus)
                    unreleased += write.held
                }
                else -> if (unreleased.isNotEmpty()) unreleased.removeAt(random.nextInt(unreleased.size)).release()
            }
        }
    }
}
