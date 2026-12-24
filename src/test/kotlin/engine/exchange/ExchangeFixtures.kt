package engine.exchange

import io.luna.game.model.def.ItemExchangeDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.IOException
import java.util.Optional

/**
 * A disk in memory that can fail at any write, having done nothing, a part or all of it.
 *
 * @author cbartram
 */
internal class FakeDisk(val files: LinkedHashMap<String, ByteArray> = LinkedHashMap()) : ExchangeDisk {

    enum class Failure { BEFORE, HALF, AFTER }

    /** Which write fails, counted from 0. */
    var failAt = -1

    var failure = Failure.BEFORE

    /** If the process is gone after the failure, so that nothing works any more. */
    var dies = false

    /** Fails every write while set. */
    var broken = false

    var writes = 0
        private set

    private var dead = false

    /** What a power cut would leave: each file as it was after the last call for it that returned. */
    private val forced = LinkedHashMap(files)

    fun copy() = FakeDisk(LinkedHashMap(files))

    fun afterPowerCut() = FakeDisk(LinkedHashMap(forced))

    private fun force(name: String) {
        val now = files[name]
        if (now == null) forced.remove(name) else forced[name] = now
    }

    fun text(name: String): String = files[name]?.toString(Charsets.UTF_8) ?: ""

    fun put(name: String, text: String) {
        files[name] = text.toByteArray(Charsets.UTF_8)
        force(name)
    }

    override fun list() = files.keys.toList()

    override fun read(name: String) = files[name]?.copyOf()

    override fun size(name: String): Long {
        if (dead || broken) throw IOException("The disk is gone.")
        return files[name]?.size?.toLong() ?: 0L
    }

    override fun append(name: String, bytes: ByteArray) = write(name,
        half = { files[name] = (files[name] ?: ByteArray(0)) + bytes.copyOf(bytes.size / 2) },
        all = { files[name] = (files[name] ?: ByteArray(0)) + bytes })

    override fun truncate(name: String, length: Long) = write(name,
        half = {},
        all = { files[name]?.let { files[name] = it.copyOf(minOf(it.size, length.toInt())) } })

    override fun replace(name: String, contents: String) = write(name,
        half = { files["$name.123.tmp"] = contents.substring(0, contents.length / 2).toByteArray(Charsets.UTF_8) },
        all = { files[name] = contents.toByteArray(Charsets.UTF_8) })

    override fun delete(name: String) = write(name, half = {}, all = { files.remove(name) })

    private fun write(name: String, half: () -> Unit, all: () -> Unit) {
        if (dead || broken) throw IOException("The disk is gone.")
        if (writes++ != failAt) {
            all()
            force(name)
            return
        }
        when (failure) {
            Failure.BEFORE -> Unit
            Failure.HALF -> half()
            Failure.AFTER -> all()
        }
        dead = dies
        throw IOException("The disk failed.")
    }
}

/**
 * What the exchange should hold, worked out from the events alone, without the code that reads the files.
 *
 * @author cbartram
 */
internal class Mirror : ExchangeListener {

    private val offers = sortedMapOf<Long, ExchangeOffer>()

    private val limits = HashMap<Pair<String, Any>, BuyCount>()

    private val away = sortedMapOf<String, Long>()

    private val history = sortedMapOf<String, List<FinishedOffer>>()

    private var nextId = 1L

    override fun onEvent(event: ExchangeEvent) {
        when (event) {
            is ExchangeEvent.Placed -> {
                offers[event.offer.id] = event.offer
                nextId = event.offer.id + 1
            }
            is ExchangeEvent.Traded -> with(event.trade) {
                for (offer in listOf(buy, sell)) {
                    offers[offer.id] = offer
                    if (offer.state == OfferState.FINISHED) finished(offer, time)
                }
                val key = buy.account to (event.count?.group ?: itemId)
                event.count?.let { limits[key] = limits.getValue(key).let { c -> c.copy(bought = c.bought + quantity) } }
            }
            is ExchangeEvent.Aborted -> {
                offers[event.offer.id] = event.offer
                if (event.offer.filled > 0) finished(event.offer, event.time)
            }
            is ExchangeEvent.Collected ->
                if (event.offer.isDone) offers.remove(event.offer.id) else offers[event.offer.id] = event.offer
            is ExchangeEvent.LimitStarted -> limits[event.account to (event.group ?: event.itemId)] =
                BuyCount(event.account, event.itemId, event.group, event.since, 0)
            is ExchangeEvent.LimitEnded -> limits.remove(event.account to (event.group ?: event.itemId))
            is ExchangeEvent.Away ->
                if (event.since == null) away.remove(event.account) else away[event.account] = event.since
        }
    }

    private fun finished(offer: ExchangeOffer, time: Long) {
        history[offer.account] = (history[offer.account].orEmpty() + FinishedOffer(offer, time)).takeLast(40)
    }

    fun view() = ExchangeState(nextId, offers.values.toList(), limits.values.sortedWith(ORDER), LinkedHashMap(away),
        history.values.flatten())

    companion object {
        val ORDER = compareBy<BuyCount>({ it.account }, { it.since }, { it.itemId })
    }
}

/**
 * The exchange that the tests of its files use.
 *
 * @author cbartram
 */
internal object ExchangeFixtures {

    const val SLOTS = 8
    const val PAUSE_DAYS = 7
    const val ITEMS = 3

    /** Two items share a limit, and the third is exempt from the tax. */
    fun definition(item: Int): ItemExchangeDefinition = when (item) {
        0, 1 -> ItemExchangeDefinition(item, 30, Optional.of("potion"), false)
        else -> ItemExchangeDefinition(item, 20, Optional.empty(), true)
    }

    fun exchange(clock: () -> Long, definition: (Int) -> ItemExchangeDefinition? = ::definition,
                 pauseDays: Int = PAUSE_DAYS, listed: (Int) -> Boolean = { true }) =
        GrandExchange(SLOTS, pauseDays, { clock() }, { listed(it) }, { definition(it) }, 2)

    /** The state with its limits in the order of [Mirror]. */
    fun view(exchange: GrandExchange): ExchangeState =
        exchange.state().let { it.copy(limits = it.limits.sortedWith(Mirror.ORDER)) }

    /** Checks the state and that the books hold the open offers in the order in which they trade. */
    fun assertSame(expected: ExchangeState, exchange: GrandExchange, where: String) {
        assertEquals(expected, view(exchange), where)
        val open = expected.offers.filter { it.state == OfferState.OPEN }.groupBy { it.itemId to it.type }
        for (item in 0 until ITEMS) {
            assertEquals(open[item to OfferType.BUY].orEmpty().sortedWith(compareBy({ -it.price }, { it.id })),
                exchange.book(item, OfferType.BUY), where)
            assertEquals(open[item to OfferType.SELL].orEmpty().sortedWith(compareBy({ it.price }, { it.id })),
                exchange.book(item, OfferType.SELL), where)
        }
    }
}
