package engine.exchange

import engine.exchange.Items.COINS
import engine.exchange.Items.FEATHER
import engine.exchange.Items.LOGS
import engine.exchange.Items.LOGS_NOTE
import engine.exchange.Items.WHIP
import engine.exchange.Items.WHIP_NOTE
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.persistence.PlayerData
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.`when`
import java.nio.file.Path
import kotlin.random.Random

/**
 * Several players place, abort, collect, trade by hand, bank, die and log out at random, and the server dies at random.
 * The sum of every item and of the coins over all saves and the exchange stays the same, also with disks that fail.
 *
 * @author cbartram
 */
internal class ExchangeConservationTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun items() = Items.initialize()

        @JvmStatic
        @AfterAll
        fun removeItems() = Items.close()

        private val NAMES = listOf("alice", "bob", "carol", "dan")
        private val TRADED = listOf(LOGS, FEATHER, WHIP)

        /** Many more seeds, see build.gradle.kts. */
        private val LONG = System.getProperty("exchange.longTests") == "true"
    }

    @TempDir
    lateinit var folder: Path

    private class Counts {
        var placed = 0
        var collected = 0
        var aborted = 0
        var traded = 0
        var crashes = 0
        var filled = 0
    }

    @Test
    fun nothingIsMadeOrLost() = run(1L..if (LONG) 40L else 6L, faults = false)

    @Test
    fun nothingIsMadeOrLostWithDisksThatFail() = run(100L..if (LONG) 160L else 109L, faults = true)

    private fun run(seeds: LongRange, faults: Boolean) {
        val counts = Counts()
        for (seed in seeds) play(seed, faults, counts)
        // Enough of everything happened for the sums to mean something.
        val n = seeds.count()
        assertTrue(counts.placed > 10 * n && counts.filled > 2 * n && counts.collected > 2 * n && counts.aborted > n &&
                counts.traded > n && counts.crashes > 2 * n, "placed ${counts.placed}, filled ${counts.filled}, " +
                "collected ${counts.collected}, aborted ${counts.aborted}, traded ${counts.traded}, " +
                "crashes ${counts.crashes}")
    }

    private fun play(seed: Long, faults: Boolean, counts: Counts) {
        val random = Random(seed)
        val server = ExchangeWorld(folder.resolve("$seed"), limits = false)
        for (name in NAMES) {
            server.create(name,
                listOf(Item(COINS, 3000), Item(LOGS_NOTE, 40), Item(FEATHER, 300), Item(WHIP_NOTE, 10), Item(LOGS, 4)),
                listOf(Item(COINS, 3000), Item(LOGS, 20), Item(FEATHER, 100)))
        }
        val totals = server.totals()
        // What an account that is logged out owns, which its save may not have yet.
        val away = HashMap<String, PlayerData>()
        val dead = HashSet<String>()

        fun total(): Map<Int, Long> {
            val sum = sortedMapOf<Int, Long>()
            sum.putAll(server.totals())
            // Replace what the files say about accounts that are away by what they had when they left.
            for ((name, data) in away) {
                val stored = server.saves.loadPlayer(null, name)!!
                for ((saved, sign) in listOf(stored to -1, data to 1)) {
                    for (item in saved.inventory + saved.bank) {
                        val id = if (item.id == LOGS_NOTE) LOGS else if (item.id == WHIP_NOTE) WHIP else item.id
                        sum.merge(id, sign * item.amount.toLong(), Long::plus)
                    }
                }
            }
            sum.values.removeIf { it == 0L }
            return sum
        }

        fun move(from: ItemContainer, to: ItemContainer) {
            val item = from.filterNotNull().randomOrNull(random) ?: return
            val fromAfter = from.workingCopy()
            val toAfter = to.workingCopy()
            val amount = 1 + random.nextInt(minOf(item.amount, 50))
            val moved = item.withAmount(amount)
            val plain = if (moved.id == LOGS_NOTE) Item(LOGS, amount) else
                if (moved.id == WHIP_NOTE) Item(WHIP, amount) else moved
            if (fromAfter.removeExactly(moved) && toAfter.addExactly(plain)) {
                from.replaceContents(fromAfter, to, toAfter)
            }
        }

        fun countFills() =
            server.exchange.addUnsavedListener { if (it is ExchangeEvent.Traded) counts.filled++ }
        countFills()

        fun restart() {
            server.crash()
            countFills()
            away.clear()
            dead.clear()
            counts.crashes++
            assertEquals(totals, server.totals(), "seed $seed, after a restart")
        }

        repeat(500) { turn ->
            val name = NAMES.random(random)
            val bot = server.online[name]
            val where = "seed $seed, turn $turn"
            when (random.nextInt(100)) {
                in 0..17 -> if (bot != null) {
                    val session = server.service.open(bot)
                    session.setUp(OfferType.entries.random(random))
                    session.itemId = TRADED.random(random)
                    session.quantity = 1 + random.nextInt(8)
                    session.price = 1 + random.nextInt(60)
                    if (session.confirm() is ExchangeResult.Placed) counts.placed++
                }
                in 18..23 -> if (bot != null) {
                    val session = server.service.open(bot)
                    val offer = session.offers().randomOrNull(random)
                    if (offer != null && session.abort(offer.slot) is ExchangeResult.Aborted) counts.aborted++
                }
                in 24..41 -> if (bot != null) {
                    val session = server.service.open(bot)
                    val offer = session.offers().filter { it.readyItems > 0 || it.readyCoins > 0 }.randomOrNull(random)
                    if (offer != null && session.collect(offer.slot, random.nextBoolean(), random.nextBoolean(),
                            items = random.nextInt(5) != 0, coins = random.nextInt(5) != 0)
                                is ExchangeResult.Collected) counts.collected++
                }
                in 42..47 -> {
                    val other = NAMES.random(random)
                    if (bot != null && other != name && other in server.online && name !in dead && other !in dead) {
                        val given = bot.inventory.filterNotNull().randomOrNull(random)
                        val taken = server.online.getValue(other).inventory.filterNotNull().randomOrNull(random)
                        fun part(item: Item?) = item?.withAmount(1 + random.nextInt(minOf(item.amount, 20)))
                        if (server.trade(name, other, part(given), part(taken))) counts.traded++
                    }
                }
                in 48..51 -> if (bot != null && name !in dead) {
                    if (random.nextBoolean()) move(bot.inventory, bot.bank) else move(bot.bank, bot.inventory)
                }
                in 52..54 -> if (bot != null) {
                    away[name] = server.snapshot(name, bot)
                    server.logout(name)
                    dead -= name
                } else {
                    // A login fails while the files do.
                    runCatching { server.login(name) }.onSuccess { away.remove(name) }
                }
                55, 56 -> if (bot != null) {
                    val alive = dead.remove(name)
                    if (!alive) dead += name
                    `when`(bot.health).thenReturn(if (alive) 99 else 0)
                }
                57, 58 -> if (bot != null) server.autosave(name)
                in 59..72 -> server.worker.step()
                in 73..89 -> repeat(1 + random.nextInt(4)) { server.store.writeNext() }
                in 90..93 -> server.service.tick()
                94 -> restart()
                95 -> server.settle()
                96 -> if (faults) server.breakJournal(random.nextInt(3) == 0)
                97 -> if (faults) server.saves.broken = random.nextInt(3) == 0
                98 -> if (faults) server.disk.broken = random.nextInt(3) == 0
                99 -> if (faults) {
                    server.disk.failAt = server.disk.writes + random.nextInt(3)
                    server.disk.failure = FakeDisk.Failure.entries.random(random)
                }
            }
            assertEquals(totals, total(), where)
        }
        restart()
    }
}
