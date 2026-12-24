package engine.exchange

import org.apache.logging.log4j.LogManager
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import java.util.function.LongSupplier
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * What happened to the exchange while something was held back, see [ExchangeStore.holding].
 *
 * [changes] are the lines of the offers that were placed and of what was collected, to be put into a journal and given
 * to [ExchangeService.applyJournaled] after a crash, in the order in which they were made. Trades are not among them:
 * after a restart offers are matched again. Nothing that happened during or after the action reaches the disk until
 * [release].
 *
 * [written] completes once the changes of the action are in the log, from when the journal does not need them any more.
 * It completes on the writer thread, so what hangs on it must not take long or touch the game.
 *
 * @author cbartram
 */
class Held<T> internal constructor(
    val result: T,
    val changes: List<String>,
    val written: CompletableFuture<Unit>,
    private val releaser: () -> Unit
) {

    /**
     * Lets the changes go to the disk. It may be called from any thread, and more than once.
     */
    fun release() = releaser()

    /**
     * Releases once the journal is written. If it cannot be written, the changes stay held, which soon closes the
     * exchange.
     */
    fun releaseWhen(journalWritten: CompletableFuture<*>) {
        journalWritten.whenComplete { _, error ->
            if (error == null) release()
            else LogManager.getLogger(Held::class.java)
                .error("The journal for {} Grand Exchange change(s) was not written.", changes.size, error)
        }
    }
}

/**
 * Keeps a [GrandExchange] on the disk. Every change is a line in `log.jsonl` with a number that only goes up, and from
 * time to time `state.json` takes the place of the log. [load] makes the exchange again from the two by applying the
 * recorded results, so nothing is matched or worked out again.
 *
 * The game thread only queues. One writer thread does all the work on the disk, in the order in which things happened.
 * A change is saved once its line is forced to the disk (see [FolderDisk]); only then can what it gave be collected
 * ([isSaved]) and only then do the listeners of [takeSaved] hear of it. While writing fails, takes too long or falls
 * too far behind, [isAvailable] is `false`: nothing is placed, traded, aborted or collected, and writing is tried again
 * until it works.
 *
 * What the next start does when the process dies or a power cut comes, by the moment:
 *
 * * Before a line is appended: the change never was. Nothing of it could be collected or was announced.
 * * During an append: whole lines are applied, a line without its line break is dropped and cut from the file. Offers
 *   that the missing lines would have traded are matched again.
 * * After the append, before it is forced: as during the append. A process that dies alone loses nothing.
 * * While the first line makes the log or the folder: as if the line was never appended.
 * * While the state is written or before it takes the place of the old one: the old state and the whole log are
 *   read, and the unfinished file is removed.
 * * With the new state in place and the log still there, also after a failed removal: lines that the state already has
 *   are skipped. Later lines that were added to that log are applied.
 * * After the log was removed: the state is read. The next log starts with the number of the state that it continues.
 * * While a cut off line is being cut: it is cut at the next start.
 * * With a log that ends before the state does: the log is removed, since the state has all of it.
 * * Between the line for a gap and the journaled change after it: the change is applied again.
 * * A log that continues a newer state than the one that is there, a line that is missing or cannot be read, a newer
 *   format, a change that does not fit the offers, or a file that cannot be read: the server does not start.
 *
 * While the disk fails and the server runs on, a half written append is cut off before the next try, so a line is never
 * added to it. A state that cannot be written leaves the log in place, which then goes on growing until a later state
 * works. Since nothing changes then but logins and logouts, only the last of those of each account is kept waiting.
 *
 * Every line of the log has the number after that of the line before, so a lost one is noticed. Numbers that a crash
 * lost, and that are missing before a change from a journal, are named by a line of their own.
 *
 * All functions belong to the game thread, except [Held.release], and [load] and [applyJournaled] which run before there
 * is one.
 *
 * @author cbartram
 */
internal class ExchangeStore(
    private val exchange: GrandExchange,
    private val disk: ExchangeDisk,
    private val threaded: Boolean = true,
    private val compactAfter: Int = COMPACT_AFTER,
    private val nanos: LongSupplier = LongSupplier { System.nanoTime() }
) : ExchangeGate {

    private sealed class Work(val queuedAt: Long)

    private class Change(queuedAt: Long, val number: Long, val text: String, val event: ExchangeEvent?) :
        Work(queuedAt)

    private class Barrier(queuedAt: Long) : Work(queuedAt) {
        val released = AtomicBoolean()
    }

    private class Written(queuedAt: Long) : Work(queuedAt) {
        val future = CompletableFuture<Unit>()
    }

    private class Snapshot(queuedAt: Long, val number: Long, val state: ExchangeState) : Work(queuedAt)

    private val lock = ReentrantLock()

    private val changed = lock.newCondition()

    /** Guarded by [lock]. */
    private val queue = ArrayDeque<Work>()

    /** The number of the newest change. */
    private var number = 0L

    /** The numbers that were read at the start: all up to that of the state, and these. */
    private var loadedState = 0L
    private val loaded = HashSet<Long>()

    /** The newest change of each offer that may not be on the disk yet. */
    private val lastChange = HashMap<Long, Long>()

    private var prunedAt = 0L

    private var holding: MutableList<String>? = null

    private val openHolds = AtomicInteger()

    private var changesSinceState = 0

    private var lastReport = 0L

    private val saved = ConcurrentLinkedQueue<ExchangeEvent>()

    /** The last login or logout of each account that waits for the disk to work again. */
    private val deferred = LinkedHashMap<String, ExchangeEvent.Away>()

    /** Changes from a journal are only taken between [load] and [closeJournal]. */
    private var journalOpen = false
    private val journaled = HashMap<Long, CompletableFuture<Unit>>()

    @Volatile
    private var savedNumber = 0L

    @Volatile
    private var failing = false

    @Volatile
    private var stateQueued = false

    @Volatile
    private var closed = false

    @Volatile
    private var stopped = false

    private var writer: Thread? = null

    /* These three belong to the writer. */
    private var stateNumber = 0L
    private var logLength = 0L
    private var torn = false
    private var lastFailure = 0L

    override val isAvailable: Boolean
        get() {
            if (failing) return false
            lock.withLock {
                val oldest = queue.firstOrNull() ?: return true
                return queue.size <= MAX_BACKLOG && nanos.asLong - oldest.queuedAt <= STALL_NANOS
            }
        }

    override fun isSaved(offerId: Long): Boolean = (lastChange[offerId] ?: 0L) <= savedNumber

    /**
     * If the change with this number was read at the start.
     */
    fun has(number: Long): Boolean = number <= loadedState || number in loaded

    /** The number of the newest change, saved or not. */
    internal val lastNumber: Long
        get() = number

    /** If there are changes that no state holds yet. */
    internal val isDirty: Boolean
        get() = changesSinceState > 0 || deferred.isNotEmpty()

    /** How many pieces of work wait for the disk. */
    internal val backlog: Int
        get() = lock.withLock { queue.size } + deferred.size

    /** If enough changes have gathered that the state should be written again. */
    internal val wantsSnapshot: Boolean
        get() = changesSinceState >= compactAfter && canSnapshot

    /**
     * Not while something is held back, since the state would take it to the disk before its journal.
     */
    internal val canSnapshot: Boolean
        get() = openHolds.get() == 0 && !stateQueued

    /**
     * Reads the files into the empty exchange, and records every change from now on.
     *
     * @throws IOException If something cannot be read, other than a last line that was cut off. Going on would lose
     * items.
     */
    fun load() {
        var where = "the folder"
        try {
            disk.list().filter { it.startsWith("$STATE.") && it.endsWith(".tmp") }.forEach(disk::delete)

            where = STATE
            disk.read(STATE)?.let { bytes ->
                val (stateAt, state) = ExchangeCodec.decodeState(text(bytes, bytes.size))
                exchange.restore(state)
                stateNumber = stateAt
            }

            where = LOG
            var previous = 0L
            var end = 0
            disk.read(LOG)?.let { bytes ->
                end = bytes.lastIndexOf('\n'.code.toByte()) + 1
                if (end < bytes.size) {
                    logger.warn("The last line of the Grand Exchange log was cut off, so it is dropped: {}",
                        String(bytes, end, bytes.size - end, UTF_8))
                }
                // Also forces what is about to be applied, which the server may have died before doing.
                disk.truncate(LOG, end.toLong())
                text(bytes, end).split('\n').dropLast(1).forEachIndexed { index, text ->
                    where = "$LOG line ${index + 1}"
                    val line = ExchangeCodec.decode(text)
                    check(line is ExchangeCodec.Line.Header == (index == 0)) {
                        "A log starts with the number of its state, and only there."
                    }
                    when (line) {
                        is ExchangeCodec.Line.Header -> {
                            check(line.after <= stateNumber) {
                                "It continues the state ${line.after}, but $STATE only goes to $stateNumber."
                            }
                            previous = line.after
                        }
                        is ExchangeCodec.Line.Gap -> {
                            check(line.after == previous && line.before > previous + 1) {
                                "Changes are missing after change $previous."
                            }
                            previous = line.before - 1
                        }
                        is ExchangeCodec.Line.Change -> {
                            check(line.number == previous + 1) {
                                "Change ${line.number} comes after change $previous."
                            }
                            previous = line.number
                            if (line.number > stateNumber) {
                                exchange.apply(line.event)
                                loaded += line.number
                                changesSinceState++
                            }
                        }
                    }
                }
            }
            // The state has all of such a log, and the next change could not follow its last line.
            if (end > 0 && previous < stateNumber) disk.delete(LOG)
            loadedState = stateNumber
            number = maxOf(stateNumber, previous)
            savedNumber = number
        } catch (e: RuntimeException) {
            throw IOException("Could not read $where of the Grand Exchange. ${e.message}", e)
        } catch (e: IOException) {
            throw IOException("Could not read $where of the Grand Exchange. $e", e)
        }
        exchange.recorder = ::record
        exchange.gate = this
        journalOpen = true
    }

    /**
     * Applies a change from a journal that the log may not have, and writes it to the log. This works after [load] and
     * before [closeJournal], with the changes in the order of their numbers.
     *
     * @param change A line of [Held.changes].
     * @return Completes, on the writer thread, once the change is on the disk. Only then may the journal forget it.
     * @throws IllegalStateException If it does not fit the exchange, or comes too late.
     */
    fun applyJournaled(change: String): CompletableFuture<Unit> {
        check(journalOpen) { "Changes of a journal are only taken before the exchange starts." }
        val line = ExchangeCodec.decode(change)
        check(line is ExchangeCodec.Line.Change) { "Not a change: $change" }
        journaled[line.number]?.let { return it }
        // What was read at the start was forced to the disk then.
        if (has(line.number)) return CompletableFuture.completedFuture(Unit)
        check(line.number > number) { "Change ${line.number} of the journal is older than change $number." }
        exchange.apply(line.event)
        loaded += line.number
        val gap = if (line.number > number + 1) ExchangeCodec.gap(number, line.number) + "\n" else ""
        add(line.number, gap + change, line.event)
        val written = Written(nanos.asLong)
        enqueue(written)
        journaled[line.number] = written.future
        return written.future
    }

    /** If an action is being held, inside which no other may start. */
    internal val isHolding: Boolean
        get() = holding != null

    /** Writes what waits when there is no writer thread, which only tests do without. */
    internal fun writeIfUnthreaded() {
        if (!threaded) {
            while (writeNext()) continue
        }
    }

    /**
     * Ends the time in which changes of a journal are taken.
     */
    fun closeJournal() {
        journalOpen = false
        journaled.clear()
    }

    /**
     * Runs an action on the exchange and keeps its changes, and everything after them, off the disk until they are
     * released. This is for placing and collecting, whose change must not be saved before a journal has it together
     * with the player's save. It cannot be nested.
     */
    fun <T> holding(action: () -> T): Held<T> {
        check(holding == null) { "The exchange is already holding changes back." }
        val barrier = Barrier(nanos.asLong)
        openHolds.incrementAndGet()
        try {
            enqueue(barrier)
            val changes = ArrayList<String>()
            val before = number
            holding = changes
            val result = try {
                action()
            } finally {
                holding = null
            }
            if (number == before) {
                // Nothing to hold, and nothing is left in the queue, however often that happens while the disk fails.
                lock.withLock { queue.remove(barrier) }
                release(barrier)
                return Held(result, changes, CompletableFuture.completedFuture(Unit)) {}
            }
            val written = Written(barrier.queuedAt)
            enqueue(written)
            return Held(result, changes, written.future) { release(barrier) }
        } catch (e: Throwable) {
            // What was changed stays changed, so it has to be written. Nobody else could release this.
            release(barrier)
            throw e
        }
    }

    /**
     * Queues the whole state, which replaces the log once everything before it is written.
     */
    internal fun snapshot() {
        check(canSnapshot) { "The state cannot be taken now." }
        flushDeferred()
        stateQueued = true
        changesSinceState = 0
        enqueue(Snapshot(nanos.asLong, number, exchange.state()))
    }

    /**
     * The events whose changes have reached the disk since the last call, in order.
     */
    internal fun takeSaved(): List<ExchangeEvent> {
        val reached = savedNumber
        if (reached != prunedAt) {
            lastChange.values.removeIf { it <= reached }
            prunedAt = reached
        }
        return generateSequence { saved.poll() }.toList()
    }

    /**
     * Says once a minute that the exchange is closed because of the disk.
     */
    internal fun report() {
        if (isAvailable || nanos.asLong - lastReport < REPORT_NANOS && lastReport != 0L) return
        lastReport = nanos.asLong
        val (waiting, age) = lock.withLock {
            queue.size to (queue.firstOrNull()?.let { TimeUnit.NANOSECONDS.toSeconds(nanos.asLong - it.queuedAt) } ?: 0)
        }
        logger.error("The Grand Exchange is closed because it cannot keep up with the disk: {} change(s) wait, the " +
                "oldest for {}s, {} held back.", waiting, age, openHolds.get())
    }

    /**
     * Writes what is still waiting and stops the writer. Changes that are made afterwards are not kept.
     *
     * @param timeoutMillis How long to wait for the disk.
     */
    fun close(timeoutMillis: Long) {
        flushDeferred()
        closed = true
        // Wakes a writer that is waiting to try again.
        lock.withLock { changed.signalAll() }
        var writing = false
        if (threaded) {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
            while (!isIdle() && System.nanoTime() < deadline) Thread.sleep(10)
            stopped = true
            lock.withLock { changed.signalAll() }
            writer?.join(1000)
            writing = writer?.isAlive == true
        } else {
            while (writeNext()) continue
        }
        val left = lock.withLock { queue.filterIsInstance<Change>() }
        if (left.isNotEmpty()) {
            // A write that has not returned may still succeed.
            val fate = if (writing) "are still being written and may be gone" else "could not be written and are gone"
            logger.error("{} change(s) of the Grand Exchange {}:", left.size, fate)
            left.forEach { logger.error("Not saved: {}", it.text) }
        }
    }

    private fun isIdle() = lock.withLock { queue.isEmpty() }

    private fun record(event: ExchangeEvent) {
        if (event is ExchangeEvent.Away && !closed && !isAvailable) {
            deferred[event.account] = event
            return
        }
        flushDeferred()
        val next = number + 1
        val text = ExchangeCodec.encode(next, event)
        if (event is ExchangeEvent.Placed || event is ExchangeEvent.Collected) holding?.add(text)
        if (closed) {
            logger.error("A change was made after the Grand Exchange was closed and is not kept: {}", text)
            return
        }
        add(next, text, event)
    }

    /**
     * Queues the logins and logouts that were kept back.
     */
    fun flushDeferred() {
        if (deferred.isEmpty()) return
        val waiting = deferred.values.toList()
        deferred.clear()
        waiting.forEach { add(number + 1, ExchangeCodec.encode(number + 1, it), it) }
    }

    private fun add(next: Long, text: String, event: ExchangeEvent) {
        number = next
        when (event) {
            is ExchangeEvent.Placed -> lastChange[event.offer.id] = next
            is ExchangeEvent.Aborted -> lastChange[event.offer.id] = next
            is ExchangeEvent.Collected -> lastChange[event.offer.id] = next
            is ExchangeEvent.Traded -> {
                lastChange[event.trade.buy.id] = next
                lastChange[event.trade.sell.id] = next
            }
            else -> Unit
        }
        changesSinceState++
        enqueue(Change(nanos.asLong, next, text, event))
    }

    private fun enqueue(work: Work) {
        lock.withLock {
            queue.addLast(work)
            changed.signalAll()
        }
        if (threaded && writer == null && !closed) {
            writer = thread(name = "GrandExchangeWriterThread", isDaemon = true) { write() }
        }
    }

    private fun release(barrier: Barrier) {
        if (barrier.released.compareAndSet(false, true)) {
            openHolds.decrementAndGet()
            lock.withLock { changed.signalAll() }
        }
    }

    /**
     * The writer thread.
     */
    private fun write() {
        var delay = RETRY_NANOS
        while (!stopped) {
            try {
                if (writeNext()) {
                    delay = RETRY_NANOS
                    continue
                }
            } catch (e: Throwable) {
                failing = true
                logger.error("The writer of the Grand Exchange failed.", e)
            }
            lock.withLock {
                if (failing) {
                    // Stopping the server ends a long wait, and from then on the waits are short.
                    val closing = closed
                    var left = if (closing) RETRY_NANOS else delay
                    while (left > 0 && !stopped && closing == closed) left = changed.awaitNanos(left)
                    delay = minOf(delay * 2, MAX_RETRY_NANOS)
                } else {
                    val head = queue.firstOrNull()
                    if (!stopped && (head == null || head is Barrier && !head.released.get())) changed.await()
                }
            }
        }
    }

    /**
     * Does the next piece of work that is waiting.
     *
     * @return `false` if nothing was done: nothing waits, something is held back, or writing failed.
     */
    internal fun writeNext(): Boolean {
        val batch = ArrayList<Change>()
        var reached: Written? = null
        val head = lock.withLock {
            val first = queue.firstOrNull() ?: return false
            if (first is Barrier) {
                if (!first.released.get()) return false
                queue.removeFirst()
                return true
            }
            if (first is Written) {
                queue.removeFirst()
                reached = first
            }
            for (work in queue) {
                if (work !is Change || batch.size == BATCH) break
                batch += work
            }
            first
        }
        reached?.let {
            it.future.complete(Unit)
            return true
        }
        if (head is Snapshot) {
            writeState(head)
            lock.withLock { queue.removeFirst() }
            stateQueued = false
            return true
        }
        try {
            append(batch)
        } catch (e: Exception) {
            val now = nanos.asLong
            if (!failing || now - lastFailure >= REPORT_NANOS) {
                lastFailure = now
                logger.error("The Grand Exchange cannot write its log, so it is closed until it can.", e)
            }
            failing = true
            return false
        }
        savedNumber = batch.last().number
        batch.forEach { change -> change.event?.let(saved::add) }
        lock.withLock { repeat(batch.size) { queue.removeFirst() } }
        if (failing) {
            failing = false
            logger.warn("The Grand Exchange can write its log again.")
        }
        return true
    }

    private fun append(batch: List<Change>) {
        if (torn) disk.truncate(LOG, logLength) else logLength = disk.size(LOG)
        val text = StringBuilder()
        if (logLength == 0L) text.append(ExchangeCodec.header(stateNumber)).append('\n')
        batch.forEach { text.append(it.text).append('\n') }
        torn = true
        disk.append(LOG, text.toString().toByteArray(UTF_8))
        torn = false
    }

    private fun writeState(snapshot: Snapshot) {
        try {
            disk.replace(STATE, ExchangeCodec.encodeState(snapshot.number, snapshot.state))
            stateNumber = snapshot.number
            disk.delete(LOG)
            torn = false
        } catch (e: Exception) {
            logger.error("The Grand Exchange could not replace its log with its state. The log is kept.", e)
        }
    }

    private fun text(bytes: ByteArray, length: Int): String = UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes, 0, length))
        .toString()

    internal companion object {
        private val logger = LogManager.getLogger()

        const val LOG = "log.jsonl"
        const val STATE = "state.json"

        /** How many changes gather in the log before the state is written again. */
        const val COMPACT_AFTER = 10_000

        private const val BATCH = 1000
        private const val MAX_BACKLOG = 20_000
        private val STALL_NANOS = TimeUnit.SECONDS.toNanos(30)
        private val RETRY_NANOS = TimeUnit.SECONDS.toNanos(1)
        private val MAX_RETRY_NANOS = TimeUnit.SECONDS.toNanos(30)
        private val REPORT_NANOS = TimeUnit.SECONDS.toNanos(60)
    }
}
