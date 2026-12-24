package engine.exchange

import engine.exchange.ExchangeFixtures.assertSame
import engine.exchange.ExchangeFixtures.exchange
import engine.exchange.ExchangeFixtures.view
import engine.exchange.GrandExchange.PlaceResult
import engine.exchange.GrandExchange.Refusal
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import io.netty.util.internal.PlatformDependent
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * The files of the exchange, what waits for them, and the holding back of changes for a journal.
 *
 * @author cbartram
 */
internal class ExchangeStoreTest {

    private var nanos = 0L

    private val disk = FakeDisk()

    private fun open(disk: ExchangeDisk = this.disk): Pair<GrandExchange, ExchangeStore> {
        val exchange = exchange({ 1_000L })
        val store = ExchangeStore(exchange, disk, threaded = false, nanos = { nanos })
        store.load()
        exchange.refresh()
        return exchange to store
    }

    private fun ExchangeStore.writeAll() {
        while (writeNext()) continue
    }

    private fun GrandExchange.offer(account: String, type: OfferType, quantity: Int = 5, price: Int = 10) =
        (place(account, type, 0, quantity, price) as PlaceResult.Placed).offer

    @Test
    fun nothingIsCollectedOrAnnouncedBeforeItIsOnTheDisk() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        val buy = exchange.offer("buyer", BUY)

        assertFalse(store.isSaved(buy.id))
        assertFalse(exchange.collect("buyer", buy.id, 5, 0))
        assertTrue(store.takeSaved().isEmpty())

        store.writeAll()

        assertTrue(store.isSaved(buy.id))
        assertEquals(4, store.takeSaved().size)
        assertTrue(exchange.collect("buyer", buy.id, 5, 0))
    }

    @Test
    fun whileTheDiskFailsNothingIsPlacedTradedAbortedOrCollected() {
        val (exchange, store) = open()
        val sell = exchange.offer("seller", SELL, 10)
        val buy = exchange.offer("buyer", BUY, 5)
        store.writeAll()
        disk.broken = true
        exchange.loggedOut("seller", 1_000)

        assertFalse(store.writeNext())
        assertFalse(store.isAvailable)
        assertEquals(PlaceResult.Refused(Refusal.UNAVAILABLE), exchange.place("other", BUY, 0, 1, 10))
        assertFalse(exchange.abort("seller", sell.id))
        assertFalse(exchange.collect("buyer", buy.id, 5, 0))
        exchange.loggedIn("seller")

        disk.broken = false
        store.writeAll()

        assertTrue(store.isAvailable)
        assertTrue(exchange.collect("buyer", buy.id, 5, 0))
        store.writeAll()
        assertSame(view(exchange), open().first, "after the disk came back")
    }

    @Test
    fun aHalfWrittenAppendIsCutOffBeforeItIsTriedAgain() {
        val (exchange, store) = open()
        exchange.offer("first", SELL)
        store.writeAll()
        disk.failAt = disk.writes
        disk.failure = FakeDisk.Failure.HALF
        exchange.offer("second", SELL)
        store.writeAll()
        assertFalse(disk.text(ExchangeStore.LOG).endsWith("\n"))

        store.writeAll()

        assertSame(view(exchange), open().first, "after the retry")
    }

    @Test
    fun aSlowDiskClosesTheExchange() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        nanos += TimeUnit.SECONDS.toNanos(31)

        assertFalse(store.isAvailable)
        assertEquals(PlaceResult.Refused(Refusal.UNAVAILABLE), exchange.place("buyer", BUY, 0, 1, 10))
        store.writeAll()
        assertTrue(store.isAvailable)
    }

    @Test
    fun heldChangesAndAllThatFollowsStayOffTheDiskUntilReleased() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        store.writeAll()
        val before = disk.text(ExchangeStore.LOG)
        val journal = ArrayList<String>()

        val held = store.holding { exchange.offer("buyer", BUY) }
        journal += held.changes
        exchange.offer("later", SELL, price = 50)
        store.writeAll()

        assertEquals(before, disk.text(ExchangeStore.LOG))
        assertFalse(held.written.isDone)
        assertFalse(store.canSnapshot)
        assertFalse(exchange.collect("buyer", held.result.id, 5, 0))
        // Only the placing is for the journal, not the trade that it caused.
        assertEquals(listOf("placed"), journal.map { it.substringAfter("\"type\":\"").substringBefore('"') })

        held.release()
        held.release()
        store.writeAll()

        val types = disk.text(ExchangeStore.LOG).lines().filter { it.isNotEmpty() }
            .map { it.substringAfter("\"type\":\"").substringBefore('"') }
        assertEquals(listOf("log", "placed", "placed", "limit_started", "traded", "placed"), types)
        assertTrue(held.written.isDone)
        assertTrue(store.canSnapshot)
    }

    @Test
    fun anErrorAfterAChangeDoesNotHoldItBackForEver() {
        val (exchange, store) = open()
        assertThrows(OutOfMemoryError::class.java) {
            store.holding {
                exchange.offer("first", SELL)
                throw OutOfMemoryError()
            }
        }
        store.writeAll()
        assertTrue(store.canSnapshot)
        assertEquals(listOf("first"), open().first.offers().map { it.account })
    }

    @Test
    fun releasesOutOfOrderKeepTheOrderOnTheDisk() {
        val (exchange, store) = open()
        val first = store.holding { exchange.offer("first", SELL) }
        val second = store.holding { exchange.offer("second", SELL) }

        second.release()
        store.writeAll()
        assertEquals("", disk.text(ExchangeStore.LOG))

        first.releaseWhen(CompletableFuture.completedFuture(Unit))
        store.writeAll()
        assertEquals(listOf("first", "second"), open().first.offers().map { it.account })
    }

    @Test
    fun aJournalThatIsNeverWrittenClosesTheExchange() {
        val (exchange, store) = open()
        val held = store.holding { exchange.offer("first", SELL) }
        held.releaseWhen(CompletableFuture.failedFuture<Unit>(IOException("No journal.")))
        store.writeAll()
        nanos += TimeUnit.SECONDS.toNanos(31)

        assertFalse(store.isAvailable)
        assertEquals("", disk.text(ExchangeStore.LOG))
    }

    @Test
    fun aJournalBringsBackAPlacingAndACollectionThatTheLogMissed() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL, 10)
        store.writeAll()
        val journal = ArrayList<String>()
        journal += store.holding { exchange.offer("buyer", BUY, 4) }.changes

        // The crash. The journal has the placing, the log does not.
        val crashed = disk.copy()
        val (read, again) = open(crashed)
        val written = journal.map(again::applyJournaled)
        assertTrue(written.none { it.isDone }, "not on the disk yet")
        assertEquals(written, journal.map(again::applyJournaled))
        again.closeJournal()
        assertThrows(IllegalStateException::class.java) { again.applyJournaled(journal.single()) }
        read.matchCrossing()
        again.writeAll()
        assertTrue(written.all { it.isDone })
        assertEquals(4, read.offersOf("buyer").single().readyItems)
        assertEquals(6, read.offersOf("seller").single().heldItems)

        // Now what was collected is in the journal and not in the log.
        val buy = read.offersOf("buyer").single()
        val taken = again.holding { read.collect("buyer", buy.id, 4, 0) }.changes
        assertEquals(1, taken.size)

        val (last, third) = open(crashed)
        (journal + taken).forEach { third.applyJournaled(it) }
        third.closeJournal()
        assertTrue(last.offersOf("buyer").isEmpty())
        third.writeAll()
        assertEquals(listOf("seller"), open(crashed).first.offers().map { it.account })
    }

    @Test
    fun numbersThatACrashLostBeforeAJournaledChangeAreNamedInTheLog() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        store.writeAll()
        // Two changes that are lost, then one that only the journal has.
        val first = store.holding { exchange.offer("lost", SELL, price = 99) }
        val second = store.holding { exchange.offer("buyer", BUY, price = 5) }

        val crashed = disk.copy()
        val (read, again) = open(crashed)
        second.changes.forEach { again.applyJournaled(it) }
        again.closeJournal()
        again.writeAll()

        assertTrue("\"type\":\"gap\"" in crashed.text(ExchangeStore.LOG))
        assertEquals(listOf("seller", "buyer"), open(crashed).first.offers().map { it.account })
        assertSame(view(read), open(crashed).first, "after the gap")
        assertFalse(first.written.isDone)

        // Cut between the line for the gap and the change after it, the change is applied again.
        val lines = crashed.text(ExchangeStore.LOG).split('\n').dropLast(2)
        crashed.put(ExchangeStore.LOG, lines.joinToString("") { "$it\n" })
        val (cut, third) = open(crashed)
        second.changes.forEach { third.applyJournaled(it) }
        third.writeAll()
        assertSame(view(cut), open(crashed).first, "applied again")
        assertEquals(listOf("seller", "buyer"), cut.offers().map { it.account })
    }

    @Test
    fun aMissingLineStopsTheStart() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        val buy = exchange.offer("buyer", BUY)
        store.writeAll()
        exchange.collect("buyer", buy.id, 5, 0)
        exchange.offer("later", SELL)
        store.writeAll()
        val lines = disk.text(ExchangeStore.LOG).split('\n').dropLast(1)

        for (missing in 0 until lines.size - 1) {
            val bad = FakeDisk()
            bad.put(ExchangeStore.LOG, lines.filterIndexed { index, _ -> index != missing }.joinToString("") { "$it\n" })
            assertThrows(IOException::class.java, { open(bad) }, "without line $missing")
        }
    }

    @Test
    fun loginsAndLogoutsDoNotPileUpWhileTheDiskFails() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        store.writeAll()
        disk.broken = true
        exchange.loggedOut("seller", 1)
        store.writeAll()

        repeat(1000) {
            exchange.loggedIn("seller")
            exchange.loggedOut("seller", it.toLong())
        }
        repeat(100) { store.holding { exchange.place("other", BUY, 0, 1, 1) }.release() }

        assertTrue(store.backlog <= 2, "${store.backlog}")
        disk.broken = false
        store.writeAll()
        store.flushDeferred()
        store.writeAll()
        assertSame(view(exchange), open().first, "after the disk came back")
    }

    @Test
    fun theStateTakesThePlaceOfTheLogAndTheFilesStopGrowing() {
        // Without buy limits, so that the same trade can be made again and again.
        val exchange = exchange({ 1_000L }, { null })
        val store = ExchangeStore(exchange, disk, threaded = false, compactAfter = 100)
        store.load()
        exchange.refresh()
        val sizes = ArrayList<Int>()
        repeat(4) {
            repeat(500) {
                val sell = exchange.offer("seller", SELL)
                store.writeAll()
                val buy = exchange.offer("buyer", BUY)
                store.writeAll()
                exchange.collect("buyer", buy.id, 5, 0)
                exchange.collect("seller", sell.id, 0, exchange.offersOf("seller").single().readyCoins)
                store.writeAll()
                if (store.wantsSnapshot) store.snapshot()
                store.writeAll()
                store.takeSaved()
            }
            sizes += disk.files.values.sumOf { it.size }
        }

        // Ids and counts get longer, but nothing piles up.
        assertTrue(sizes.max() < sizes.first() + 40_000, "$sizes")
        assertSame(view(exchange), open().first, "after many states")
        assertEquals(40, exchange.historyOf("buyer").size)
    }

    @Test
    fun linesThatTheStateAlreadyHasAreSkipped() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        exchange.offer("buyer", BUY)
        store.writeAll()
        val log = disk.files.getValue(ExchangeStore.LOG)
        store.snapshot()
        store.writeAll()
        disk.files[ExchangeStore.LOG] = log
        disk.put("${ExchangeStore.STATE}.99.tmp", "{\"half")

        val (read, again) = open()

        assertSame(view(exchange), read, "with the old log still there")
        assertFalse("${ExchangeStore.STATE}.99.tmp" in disk.files)

        // Later changes go into that log, and are read after the skipped ones.
        read.offer("late", SELL)
        again.writeAll()
        assertSame(view(read), open().first, "with changes added to the old log")
    }

    @Test
    fun whatCannotBeReadStopsTheStart() {
        val (exchange, store) = open()
        exchange.offer("seller", SELL)
        exchange.offer("buyer", BUY)
        store.writeAll()
        val lines = disk.text(ExchangeStore.LOG).split('\n').dropLast(1)
        fun log(vararg changed: String) = FakeDisk().apply { put(ExchangeStore.LOG, changed.joinToString("") { "$it\n" }) }

        for (bad in listOf(
            log(lines[0], "garbage", lines[2]),
            log(lines[0], "", lines[1]),
            log(lines[0], lines[2], lines[1]),
            log(lines[0], lines[1], lines[1]),
            log(lines[0], lines[1].replace("\"placed\"", "\"something_new\"")),
            log(lines[0], lines[1].replace("\"price\":10,", "")),
            log(lines[0], lines[1].replace("\"price\":10,", "\"price\":1.5,")),
            log(lines[0].replace("\"after\":0", "\"after\":7")),
            log(lines[0], lines[4]),
            log(lines[1], lines[2]),
            FakeDisk().apply { put(ExchangeStore.STATE, "") },
            FakeDisk().apply { put(ExchangeStore.STATE, "{\"v\":1,\"n\":1}") },
            FakeDisk().apply { files[ExchangeStore.LOG] = byteArrayOf(-1, -2, '\n'.code.toByte()) })) {
            assertThrows(IOException::class.java) { open(bad) }
        }

        val newer = assertThrows(IOException::class.java) { open(log(lines[0], lines[1].replace("\"v\":1", "\"v\":2"))) }
        assertTrue("newer server" in newer.message!!, newer.message)
        assertDoesNotThrow { open(log(lines[0], lines[1].replace("\"v\":1", "\"v\":1,\"from_later\":{\"a\":1}"))) }
    }

    @Test
    fun theFilesInAFolderSurviveARestart(@TempDir temp: Path) {
        val folder = temp.resolve("game").resolve("exchange")
        val exchange = exchange({ 1_000L })
        val store = ExchangeStore(exchange, FolderDisk(folder), compactAfter = 1_000_000)
        store.load()
        exchange.refresh()
        assertFalse(Files.exists(folder), "An empty exchange makes no files.")

        exchange.offer("seller", SELL, 10)
        exchange.offer("buyer", BUY, 4)
        store.close(10_000)

        // As if the server had been killed in the middle of a line.
        val log = folder.resolve(ExchangeStore.LOG)
        val whole = Files.size(log)
        Files.writeString(log, "{\"v\":1,\"n\":99,\"ty", java.nio.file.StandardOpenOption.APPEND)
        val (read, again) = open(FolderDisk(folder))
        assertSame(view(exchange), read, "from the folder")
        assertEquals(whole, Files.size(log))

        again.snapshot()
        again.writeAll()
        assertFalse(Files.exists(log))
        assertSame(view(exchange), open(FolderDisk(folder)).first, "from the state")
        assertEquals(listOf(ExchangeStore.STATE), FolderDisk(folder).list())
    }

    @Test
    fun theWriterThreadWritesAndRecovers() {
        val exchange = exchange({ 1_000L })
        disk.failAt = 0
        val store = ExchangeStore(exchange, disk)
        store.load()
        exchange.refresh()
        exchange.offer("seller", SELL)

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!(store.isAvailable && store.isSaved(1)) && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue(store.isSaved(1))
        store.close(10_000)
        assertSame(view(exchange), open().first, "written by the thread")
    }

    @Test
    fun theFolderForcesWhatItAppendsAndCuts(@TempDir folder: Path) {
        var forced = 0
        val disk = FolderDisk(folder) { channel, metaData ->
            forced++
            channel.force(metaData)
        }
        // Windows cannot force a folder, so there it is only the file.
        val directory = if (PlatformDependent.isWindows()) 0 else 1
        fun expect(count: Int, what: String, action: () -> Unit) {
            forced = 0
            action()
            assertEquals(count, forced, what)
        }

        expect(1 + 2 * directory, "a new file") { disk.append("log", byteArrayOf(1, 2, 3)) }
        expect(1, "a file that is there") { disk.append("log", byteArrayOf(4)) }
        expect(1 + directory, "a cut") { disk.truncate("log", 2) }
        expect(directory, "a removal") { disk.delete("log") }
    }

}
