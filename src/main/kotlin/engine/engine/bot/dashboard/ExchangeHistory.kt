package engine.bot.dashboard

import java.nio.file.Path
import java.time.Duration

/**
 * What happened on the Grand Exchange in the last days: each fill of two offers, how each offer of a bot ended, and how
 * much was on offer at times. It outlives a restart. Safe to call from any thread, but [load], [add] and [prune] wait
 * for the disk, so never call them from the game thread.
 *
 * The memory it takes is bounded, to about 100 MB with 1,900 bots. It holds the newest [mostFills] fills, how the
 * newest [mostEnded] offers ended, and of each bot its last [ENDED_OF_A_BOT] offers in full. [since] tells from when on
 * it has all fills and ends.
 *
 * Nothing here names a real player: whoever makes a record leaves the name out.
 *
 * @param folder The folder for the files.
 * @author cbartram
 */
internal class ExchangeHistory(folder: Path,
                               private val mostFills: Int = MOST_FILLS,
                               private val mostEnded: Int = MOST_ENDED) {

    companion object {

        /** How many fills are held in memory at most. At 5 fills a second they cover 25 hours. */
        const val MOST_FILLS = 450_000

        /** Of how many ended offers the time, the age and the reason are held in memory at most. */
        const val MOST_ENDED = 500_000

        /** How many ended offers of one bot are held in full, the newest ones. */
        const val ENDED_OF_A_BOT = 100

        private val KEPT = Duration.ofDays(DayFiles.KEPT_DAYS).toMillis()

        /** Looks at the market that lie further apart than this mean that nothing was recorded in between. */
        private val GAP = Duration.ofHours(1).toMillis()
    }

    private val fillFiles = DayFiles(folder, "exchange-fills", FillRecord::class.java)

    private val offerFiles = DayFiles(folder, "exchange-offers", OfferRecord::class.java)

    private val marketFiles = DayFiles(folder, "exchange-market", MarketSample::class.java)

    private val fills = ArrayDeque<FillRecord>()

    /** The same fills by item and by bot, each in the order of [fills]. */
    private val fillsByItem = HashMap<Int, ArrayDeque<FillRecord>>()

    private val fillsByBot = HashMap<String, ArrayDeque<FillRecord>>()

    private val ended = ArrayDeque<EndedRecord>()

    private val offersByBot = HashMap<String, ArrayDeque<OfferRecord>>()

    /** When the newest of the ended offers that are no longer held in full ended, by bot. */
    private val droppedOffers = HashMap<String, Long>()

    private val market = ArrayDeque<MarketSample>()

    /** When the two offers of each pair that can fill again filled last. */
    private val openPairs = HashMap<String, Long>()

    /** One copy of each name, however many records have it. */
    private val names = HashMap<String, String>()

    /** The time of the oldest record there has been, and of the newest one that was dropped to save memory. */
    private var begun = Long.MAX_VALUE

    private var cut = Long.MIN_VALUE

    /** When recording went on after the last gap. */
    private var resumed = Long.MIN_VALUE

    private var loaded = false

    /**
     * Reads what earlier runs of the server wrote, and deletes what is too old. Does nothing after the first time.
     */
    @Synchronized
    fun load(now: Long) {
        if (loaded) return
        loaded = true
        prune(now)
        fillFiles.readEach(now, ::keep)
        offerFiles.readEach(now, ::keep)
        marketFiles.readEach(now, ::keep)
        prune(now)
    }

    @Synchronized
    fun add(fill: FillRecord) {
        fillFiles.add(fill.time, fill)
        keep(fill)
    }

    @Synchronized
    fun add(offer: OfferRecord) {
        offerFiles.add(offer.time, offer)
        keep(offer)
    }

    @Synchronized
    fun add(sample: MarketSample) {
        marketFiles.add(sample.time, sample)
        keep(sample)
    }

    private fun keep(fill: FillRecord) {
        fill.buyer = fill.buyer?.let { names.getOrPut(it) { it } }
        fill.seller = fill.seller?.let { names.getOrPut(it) { it } }
        val pair = fill.pair
        fill.previous = (if (fill.again) openPairs.put(pair, fill.time) else openPairs.remove(pair)) ?: 0
        fills += fill
        fillsByItem.getOrPut(fill.item) { ArrayDeque() } += fill
        fill.buyer?.let { fillsByBot.getOrPut(it) { ArrayDeque() } += fill }
        fill.seller?.let { fillsByBot.getOrPut(it) { ArrayDeque() } += fill }
        begun = minOf(begun, fill.time)
        while (fills.size > mostFills) {
            cut = maxOf(cut, fills.first().time)
            dropFill()
        }
    }

    private fun keep(offer: OfferRecord) {
        offer.account = names.getOrPut(offer.account) { offer.account }
        val own = offersByBot.getOrPut(offer.account) { ArrayDeque() }
        own += offer
        if (own.size > ENDED_OF_A_BOT) droppedOffers[offer.account] = own.removeFirst().time
        ended += EndedRecord(offer.time, offer.age, offer.reason == OfferRecord.FILLED)
        begun = minOf(begun, offer.time)
        while (ended.size > mostEnded) cut = maxOf(cut, ended.removeFirst().time)
    }

    private fun keep(sample: MarketSample) {
        if (market.isNotEmpty() && sample.time - market.last().time > GAP) resumed = sample.time
        market += sample
        begun = minOf(begun, sample.time)
        // One sample from before the 7 days tells how the market was when they began.
        while (market.size > 1 && market[1].time <= sample.time - KEPT) market.removeFirst()
    }

    private fun dropFill() {
        val fill = fills.removeFirst()
        drop(fillsByItem, fill.item)
        fill.buyer?.let { drop(fillsByBot, it) }
        fill.seller?.let { drop(fillsByBot, it) }
    }

    /** Removes the oldest record of one key, which is the one that was dropped from the whole list. */
    private fun <K, V> drop(index: HashMap<K, ArrayDeque<V>>, key: K) {
        val records = index[key] ?: return
        records.removeFirst()
        if (records.isEmpty()) index.remove(key)
    }

    /**
     * Deletes the files and forgets the records that are older than 7 days. It needs no new records for that.
     */
    @Synchronized
    fun prune(now: Long) {
        fillFiles.prune(now)
        offerFiles.prune(now)
        marketFiles.prune(now)
        val oldest = now - KEPT
        while (fills.isNotEmpty() && fills.first().time < oldest) dropFill()
        while (ended.isNotEmpty() && ended.first().time < oldest) ended.removeFirst()
        offersByBot.values.removeIf { own ->
            while (own.isNotEmpty() && own.first().time < oldest) own.removeFirst()
            own.isEmpty()
        }
        while (market.size > 1 && market[1].time <= oldest) market.removeFirst()
        droppedOffers.values.removeIf { it < oldest }
        openPairs.values.removeIf { it < oldest }
    }

    /**
     * From when on every fill and ended offer is here, or `null` if nothing was ever recorded. It is as far back as the
     * records go, or later if older ones were dropped to save memory or if the looks at the market show a gap.
     */
    @Synchronized
    fun since(): Long? = if (begun == Long.MAX_VALUE) null
        else maxOf(begun, resumed, if (cut == Long.MIN_VALUE) begun else cut + 1)

    /**
     * The fills since a time, with the oldest first.
     */
    @Synchronized
    fun fills(since: Long): List<FillRecord> = fills.filter { it.time >= since }

    /**
     * The fills of one item since a time.
     */
    @Synchronized
    fun fillsOfItem(item: Int, since: Long): List<FillRecord> =
        fillsByItem[item]?.filter { it.time >= since }.orEmpty()

    /**
     * The fills in which one bot bought or sold since a time.
     */
    @Synchronized
    fun fillsOfBot(bot: String, since: Long): List<FillRecord> =
        fillsByBot[bot]?.filter { it.time >= since }.orEmpty()

    /**
     * The last fill of an item since a time.
     */
    @Synchronized
    fun lastFill(item: Int, since: Long): FillRecord? = fillsByItem[item]?.lastOrNull()?.takeIf { it.time >= since }

    /**
     * How the offers of bots ended since a time, with the oldest first.
     */
    @Synchronized
    fun ended(since: Long): List<EndedRecord> = ended.filter { it.time >= since }

    /**
     * The last offers of one bot that ended since a time.
     */
    @Synchronized
    fun offersOfBot(bot: String, since: Long): List<OfferRecord> =
        offersByBot[bot]?.filter { it.time >= since }.orEmpty()

    /**
     * If offers of one bot that ended since a time are missing from [offersOfBot], because only so many are held.
     */
    @Synchronized
    fun hasMoreOffersOfBot(bot: String, since: Long): Boolean = droppedOffers[bot]?.let { it >= since } == true

    /**
     * How much was on offer at a time, or `null` if nobody looked within [slack] before it.
     */
    @Synchronized
    fun marketAt(time: Long, slack: Long): MarketSample? =
        market.lastOrNull { it.time <= time }?.takeIf { time - it.time <= slack }
}

/**
 * The last [count] trades in some fills, each as its fills, with the trade that filled last at the end.
 *
 * @param fills The fills of a time, with the oldest first.
 * @param start When that time began.
 */
internal fun lastTrades(fills: List<FillRecord>, count: Int, start: Long): List<List<FillRecord>> {
    val trades = LinkedHashMap<String, ArrayList<FillRecord>>()
    var open = 0
    for (index in fills.indices.reversed()) {
        val fill = fills[index]
        var trade = trades[fill.pair]
        if (trade == null) {
            if (trades.size == count) {
                if (open == 0) break
                continue
            }
            trade = ArrayList()
            trades[fill.pair] = trade
            if (fill.repeats(start)) open++
        } else if (!fill.repeats(start)) {
            open--
        }
        trade += fill
    }
    return trades.values.reversed().map { it.asReversed() }
}

/**
 * One fill of a buy offer and a sell offer, as it is written to the disk.
 *
 * @property time When they traded, in epoch milliseconds.
 * @property quantity How many changed hands.
 * @property price What was paid for each, before tax.
 * @property tax The sales tax of all of them.
 * @property guide What the economy said one was worth then.
 * @property buyer The bot that bought, or `null` for a real player. [seller] is the same for the other side.
 * @property buy The id of the buy offer. Ids only go up, so the lower of [buy] and [sell] was there first.
 * @property again If both offers were still open after it, so that the two can fill again.
 * @property buyWaited How long the buy offer had been there, in milliseconds. [sellWaited] is the same for the other.
 * @author cbartram
 */
internal class FillRecord(val time: Long,
                          val item: Int,
                          val quantity: Int,
                          val price: Int,
                          val tax: Long,
                          val guide: Long,
                          var buyer: String?,
                          var seller: String?,
                          val buy: Long,
                          val sell: Long,
                          val buyWaited: Long,
                          val sellWaited: Long,
                          val again: Boolean = false) {

    /** When these two offers filled before, or 0. [ExchangeHistory] sets it, and it is not written. */
    @Transient
    var previous = 0L

    /** If an earlier fill of the same two offers is part of the time that began at [start]. */
    fun repeats(start: Long) = previous != 0L && previous >= start

    /** What was paid for all of them, before tax. */
    val value: Long
        get() = quantity.toLong() * price

    /** Names the two offers. */
    val pair: String
        get() = "$buy:$sell"

    /** If the sell offer was there first, so that the buyer came last. */
    val sellWasFirst: Boolean
        get() = sell < buy
}

/**
 * How an offer of a bot ended, as it is written to the disk.
 *
 * @property time When it ended, in epoch milliseconds.
 * @property buying If it was a buy offer.
 * @property coins What a buyer paid, or what a seller was given after [tax].
 * @property placedAt When it was placed.
 * @property reason [FILLED] or [ABORTED].
 * @author cbartram
 */
internal class OfferRecord(val time: Long,
                           val offer: Long,
                           var account: String,
                           val buying: Boolean,
                           val item: Int,
                           val quantity: Int,
                           val filled: Int,
                           val price: Int,
                           val coins: Long,
                           val tax: Long,
                           val placedAt: Long,
                           val reason: String) {
    companion object {
        const val FILLED = "filled"
        const val ABORTED = "aborted"
    }

    /** How long it was on the exchange, in milliseconds. */
    val age: Long
        get() = maxOf(0, time - placedAt)
}

/**
 * What the rates of the market need to know about an ended offer of a bot.
 *
 * @property age How long it was on the exchange, in milliseconds.
 * @author cbartram
 */
internal class EndedRecord(val time: Long, val age: Long, val filled: Boolean)

/**
 * How much was on offer at one time.
 *
 * @property openOffers Every open offer.
 * @property coins The coins that offers of bots held, those to collect included.
 * @property goods What the items in offers of bots were worth, those to collect included.
 * @author cbartram
 */
internal class MarketSample(val time: Long, val openOffers: Int, val coins: Long, val goods: Long)
