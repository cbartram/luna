package engine.bot.dashboard

import com.google.common.collect.ImmutableList
import engine.exchange.ExchangeOffer
import engine.exchange.OfferState
import engine.exchange.OfferType
import engine.exchange.UsedUpLimit
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import java.time.Duration
import java.time.Instant

/**
 * The Grand Exchange as it was on one tick, copied on the game thread. Immutable, so any thread may read it.
 *
 * @property enabled If new offers can be placed.
 * @property offers Every offer in a slot, or those of one account.
 * @property bots Which owners of the [offers] are bots.
 * @property paused Which of those bots have their offers paused.
 * @property guide The guide price of the items on offer.
 * @author cbartram
 */
internal class ExchangeCopy(val time: Instant,
                            val enabled: Boolean,
                            val taxOn: Boolean,
                            val offers: List<ExchangeOffer>,
                            val bots: Set<String>,
                            val paused: Set<String>,
                            val guide: Map<Int, Long>) {

    companion object {

        /**
         * Copies the exchange. It asks once about each account and each item, however many offers they have.
         *
         * @param isBot If an account is a bot's.
         * @param isPaused If the offers of a bot are paused.
         * @param priceOf Finds the guide price of an item without changing the economy.
         */
        fun of(time: Instant, enabled: Boolean, taxOn: Boolean, offers: List<ExchangeOffer>,
               isBot: (String) -> Boolean, isPaused: (String) -> Boolean, priceOf: (Int) -> Long): ExchangeCopy {
            val accounts = HashSet<String>()
            val guide = HashMap<Int, Long>()
            for (offer in offers) {
                accounts += offer.account
                if (offer.itemId !in guide) guide[offer.itemId] = priceOf(offer.itemId)
            }
            val bots = accounts.filterTo(HashSet(), isBot)
            return ExchangeCopy(time, enabled, taxOn, offers, bots, bots.filterTo(HashSet(), isPaused), guide)
        }
    }

    /** The offers that can still trade. */
    val open: List<ExchangeOffer> by lazy { offers.filter { it.state == OfferState.OPEN } }

    /** What the offers of bots hold. */
    val botHoldings: Holdings by lazy { Holdings.of(offers.filter { it.account in bots }) { guide[it] ?: 0 } }

    /** The owner of an offer, or `null` for a real player, who is never named. */
    fun owner(offer: ExchangeOffer): String? = offer.account.takeIf { it in bots }
}

/**
 * Works out the answers about the Grand Exchange from a copy of it and its history. Safe to call from any thread.
 *
 * Every trade, rate and ranking comes from the history, which has only trades with a bot in them. A real player is never
 * named. The offers of real players show in the order book of their item, and nowhere with their progress or age.
 *
 * @author cbartram
 */
internal class ExchangeSnapshots(private val history: EconomyHistory, private val nameOf: (Int) -> String) {

    private val records: ExchangeHistory
        get() = history.exchange

    /**
     * What a number of trades moved. It counts the fills of the same two offers as one trade.
     */
    private class Sum {
        var trades = 0
        var quantity = 0L
        var value = 0L
        var lastPrice = 0

        fun add(fill: FillRecord, start: Long) {
            if (!fill.repeats(start)) trades++
            quantity += fill.quantity
            value += fill.value
            lastPrice = fill.price
        }

        fun amounts() = Amounts(trades, quantity, value)
    }

    private fun sumOf(fills: List<FillRecord>, start: Long) = Sum().also { sum -> fills.forEach { sum.add(it, start) } }

    private fun <K> sumsBy(fills: List<FillRecord>, start: Long, key: (FillRecord) -> K): Map<K, Sum> {
        val sums = HashMap<K, Sum>()
        for (fill in fills) sums.getOrPut(key(fill)) { Sum() }.add(fill, start)
        return sums
    }

    private fun describe(trade: List<FillRecord>): DealSnapshot {
        val fill = trade.first()
        return DealSnapshot(Instant.ofEpochMilli(trade.last().time), fill.item, nameOf(fill.item),
            trade.sumOf { it.quantity.toLong() }, fill.price, trade.sumOf { it.value }, trade.sumOf { it.tax },
            fill.seller, fill.buyer, fill.sellWasFirst,
            fill.seller?.let { fill.sellWaited / 1000 }, fill.buyer?.let { fill.buyWaited / 1000 })
    }

    private fun latest(fills: List<FillRecord>, start: Long) =
        ImmutableList.copyOf(lastTrades(fills, MOST_LATEST, start).asReversed().map(::describe))

    /**
     * From when on the records of the time are complete, or `null` while there are none.
     */
    private fun recordedSince(start: Long): Instant? = records.since()?.let { Instant.ofEpochMilli(maxOf(start, it)) }

    /**
     * The whole market.
     */
    fun market(copy: ExchangeCopy, span: HistorySpan): ExchangeSnapshot {
        val length = Duration.ofHours(span.hours.toLong()).toMillis()
        val now = copy.time.toEpochMilli()
        val start = now - length
        val fills = records.fills(start)
        val hand = history.byHand(start)
        val open = copy.open
        val holdings = copy.botHoldings

        // There is nothing to compare with unless the records reach back over the whole time before. Only the files of
        // 7 days are kept, so a week never has that.
        val from = start - length
        val reached = records.since()
        val before = if (span.hours > 24 || reached == null || reached > from) null else {
            totals(records.fills(from).filter { it.time < start }, from,
                history.byHand(from).filter { it.time < start }, records.ended(from).filter { it.time < start })
        }
        val then = records.marketAt(start, MARKET_SLACK.toMillis())

        val fillsByHour = fills.groupBy { hourOf(it.time) }
        val handByHour = hand.groupBy { hourOf(it.time) }
        val items = sumsBy(fills, start) { it.item }

        return ExchangeSnapshot(copy.time, span.hours, copy.enabled, copy.taxOn,
            now = OnOffer(open.size, open.count { it.type == OfferType.BUY }, open.count { it.type == OfferType.SELL },
                holdings.coins, holdings.goods),
            totals = totals(fills, start, hand, records.ended(start)),
            before = before,
            openBefore = then?.let { MarketThen(it.openOffers, it.coins, it.goods) },
            hourly = ImmutableList.copyOf((fillsByHour.keys + handByHour.keys).sorted().map { hour ->
                val exchanged = fillsByHour[hour].orEmpty()
                ExchangeHour(Instant.ofEpochMilli(hour * HOUR), sumOf(exchanged, start).amounts(),
                    amounts(handByHour[hour].orEmpty()), exchanged.sumOf { it.tax })
            }),
            mostTraded = ImmutableList.copyOf(items.map { (item, sum) ->
                TradedItem(item, nameOf(item), sum.trades, sum.quantity, sum.value, sum.lastPrice)
            }.sortedWith(compareByDescending<TradedItem> { it.value }.thenBy { it.name }).take(MOST_RANKED)),
            wanted = oneSided(open, OfferType.BUY),
            offered = oneSided(open, OfferType.SELL),
            traders = traders(fills, start),
            latest = latest(fills, start),
            since = recordedSince(start))
    }

    private fun totals(fills: List<FillRecord>, start: Long, hand: List<TradeSample>,
                       ended: List<EndedRecord>): Totals {
        val exchange = sumOf(fills, start).amounts()
        val byHand = amounts(hand)
        val trades = exchange.trades + byHand.trades
        val filled = ended.filter { it.filled }.map { it.age / 1000 }.sorted()
        return Totals(
            Amounts(trades, exchange.quantity + byHand.quantity, exchange.value + byHand.value), exchange, byHand,
            fills.sumOf { it.tax },
            if (trades == 0) null else rounded(exchange.trades.toDouble() / trades),
            ended.size, filled.size,
            if (ended.isEmpty()) null else rounded(filled.size.toDouble() / ended.size),
            median(filled))
    }

    private fun median(sorted: List<Long>): Long? = when {
        sorted.isEmpty() -> null
        sorted.size % 2 == 1 -> sorted[sorted.size / 2]
        else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    }

    /**
     * Sums up trades made by hand. A trade with coins on one side only is worth those coins, and any other one the guide
     * value of its larger side.
     */
    private fun amounts(hand: List<TradeSample>): Amounts {
        var quantity = 0L
        var value = 0L
        for (trade in hand) {
            val sides = listOf(trade.first, trade.second)
            quantity += sides.sumOf { side -> side.filter { it.id != BotIndex.COINS }.sumOf { it.amount } }
            val coins = sides.singleOrNull { side -> side.any { it.id == BotIndex.COINS } }
                ?.takeIf { side -> side.all { it.id == BotIndex.COINS } }
            value += coins?.sumOf { it.amount } ?: sides.maxOf { side -> side.sumOf { it.value } }
        }
        return Amounts(hand.size, quantity, value)
    }

    /**
     * The items that are offered on one side only, with the most coins first.
     */
    private fun oneSided(open: List<ExchangeOffer>, type: OfferType): List<OneSidedItem> =
        ImmutableList.copyOf(open.groupBy { it.itemId }
            .filterValues { offers -> offers.all { it.type == type } }
            .map { (item, offers) ->
                val best = if (type == OfferType.BUY) offers.maxOf { it.price } else offers.minOf { it.price }
                OneSidedItem(item, nameOf(item), offers.sumOf { it.remaining.toLong() }, offers.size, best)
            }
            .sortedWith(compareByDescending<OneSidedItem> { it.quantity * it.price }.thenBy { it.name })
            .take(MOST_RANKED))

    /**
     * The bots that traded the most by value. Profit is only worked out for those that are listed.
     */
    private fun traders(fills: List<FillRecord>, start: Long): List<Trader> {
        class Moved(var trades: Int = 0, var bought: Long = 0, var sold: Long = 0)

        val bots = HashMap<String, Moved>()
        for (fill in fills) {
            fill.buyer?.let {
                val moved = bots.getOrPut(it) { Moved() }
                if (!fill.repeats(start)) moved.trades++
                moved.bought += fill.value
            }
            fill.seller?.let {
                val moved = bots.getOrPut(it) { Moved() }
                if (!fill.repeats(start)) moved.trades++
                moved.sold += fill.value - fill.tax
            }
        }
        val oldest = start - Duration.ofDays(DayFiles.KEPT_DAYS).toMillis()
        return ImmutableList.copyOf(bots.entries
            .sortedWith(compareByDescending<Map.Entry<String, Moved>> { it.value.bought + it.value.sold }
                .thenBy { it.key })
            .take(MOST_RANKED)
            .map { (bot, moved) ->
                val profit = resultsOf(records.fillsOfBot(bot, oldest), bot, start).values.sumOf { it.profit }
                Trader(bot, moved.trades, moved.bought, moved.sold, moved.bought + moved.sold, profit)
            })
    }

    private class Lot(var quantity: Long, val price: Long)

    private class Result {
        var bought = 0L
        var spent = 0L
        var sold = 0L
        var earned = 0L
        var tax = 0L
        var resold = 0L
        var profit = 0L
        val lots = ArrayDeque<Lot>()
    }

    /**
     * What one bot bought and sold of each item since [start]. Profit is what a sale after tax brought above what the
     * same items cost, with the oldest purchase first. Only the purchases in [kept] are known, and what was sold without
     * a known purchase brings no profit.
     *
     * @param kept Every fill of the bot that is kept, with the oldest first.
     */
    private fun resultsOf(kept: List<FillRecord>, bot: String, start: Long): Map<Int, Result> {
        val results = HashMap<Int, Result>()
        for (fill in kept) {
            val now = fill.time >= start
            val result = results.getOrPut(fill.item) { Result() }
            if (fill.buyer == bot) {
                result.lots.addLast(Lot(fill.quantity.toLong(), fill.price.toLong()))
                if (now) {
                    result.bought += fill.quantity
                    result.spent += fill.value
                }
            } else if (fill.seller == bot) {
                val net = fill.price - fill.tax / fill.quantity
                var left = fill.quantity.toLong()
                while (left > 0 && result.lots.isNotEmpty()) {
                    val lot = result.lots.first()
                    val matched = minOf(left, lot.quantity)
                    if (now) {
                        result.resold += matched
                        result.profit += matched * (net - lot.price)
                    }
                    lot.quantity -= matched
                    left -= matched
                    if (lot.quantity == 0L) result.lots.removeFirst()
                }
                if (now) {
                    result.sold += fill.quantity
                    result.earned += fill.value - fill.tax
                    result.tax += fill.tax
                }
            }
        }
        return results
    }

    /**
     * Every item with an open offer or a trade on the exchange in the time.
     */
    fun items(copy: ExchangeCopy, span: HistorySpan): ExchangeItemsSnapshot {
        val now = copy.time.toEpochMilli()
        val start = now - Duration.ofHours(span.hours.toLong()).toMillis()
        val oldest = now - Duration.ofDays(DayFiles.KEPT_DAYS).toMillis()
        val traded = sumsBy(records.fills(start), start) { it.item }
        val offers = copy.open.groupBy { it.itemId }
        val current = history.guidePricesAt(now)
        val before = history.guidePricesAt(start)
        return ExchangeItemsSnapshot(copy.time, span.hours, copy.enabled,
            ImmutableList.copyOf((offers.keys + traded.keys).map { item ->
                val buys = offers[item].orEmpty().filter { it.type == OfferType.BUY }
                val sells = offers[item].orEmpty().filter { it.type == OfferType.SELL }
                val sum = traded[item] ?: Sum()
                val last = records.lastFill(item, oldest)
                // An item without an offer keeps the price that was last written down.
                val guide = copy.guide[item] ?: current[item] ?: last?.guide ?: 0
                ExchangeItem(item, nameOf(item), buys.maxOfOrNull { it.price }, sells.minOfOrNull { it.price },
                    buys.sumOf { it.remaining.toLong() }, sells.sumOf { it.remaining.toLong() }, sum.trades,
                    sum.quantity, sum.value, last?.price, guide, before[item] ?: guide)
            }.sortedWith(compareByDescending<ExchangeItem> { it.value }.thenBy { it.name }.thenBy { it.id })),
            since = recordedSince(start))
    }

    /**
     * One item down to its offers.
     *
     * @param id The unnoted id of the item.
     * @param guide Its guide price now.
     * @param limit How many of it one account can buy in 4 hours, or `null` without a limit.
     * @param step The side and price whose offers are listed, or `null` for the best ones of each side.
     */
    fun item(copy: ExchangeCopy, span: HistorySpan, id: Int, guide: Long, limit: Int?,
             step: Pair<OfferType, Int>? = null): ExchangeItemSnapshot {
        val now = copy.time.toEpochMilli()
        val start = now - Duration.ofHours(span.hours.toLong()).toMillis()
        val kept = records.fillsOfItem(id, now - Duration.ofDays(DayFiles.KEPT_DAYS).toMillis())
        val fills = kept.filter { it.time >= start }
        val sum = sumOf(fills, start)
        val offers = copy.open.filter { it.itemId == id }
        val buys = offers.filter { it.type == OfferType.BUY }
            .sortedWith(compareByDescending<ExchangeOffer> { it.price }.thenBy { it.id })
        val sells = offers.filter { it.type == OfferType.SELL }
            .sortedWith(compareBy<ExchangeOffer> { it.price }.thenBy { it.id })

        fun levels(side: List<ExchangeOffer>) = ImmutableList.copyOf(side.groupBy { it.price }.map { (price, at) ->
            BookLevel(price, at.sumOf { it.remaining.toLong() }, at.size)
        }.take(MOST_LEVELS))

        fun listed(offer: ExchangeOffer): BookOffer {
            val bot = copy.owner(offer)
                ?: return BookOffer(offer.type, null, offer.remaining, null, offer.price, null, null)
            return BookOffer(offer.type, bot, offer.quantity, offer.filled, offer.price,
                Instant.ofEpochMilli(offer.placedAt), bot in copy.paused)
        }

        fun who(name: (FillRecord) -> String?) = ImmutableList.copyOf(sumsBy(fills, start, name).map { (bot, moved) ->
            ItemTrader(bot, moved.trades, moved.quantity, moved.value)
        }.sortedWith(compareByDescending<ItemTrader> { it.value }.thenBy { it.username }).take(MOST_TRADERS))

        fun side(of: List<FillRecord>): PriceSide? {
            val quantity = of.sumOf { it.quantity.toLong() }
            return if (quantity == 0L) null
            else PriceSide(quantity, (of.sumOf { it.value } + quantity / 2) / quantity)
        }

        return ExchangeItemSnapshot(copy.time, span.hours, copy.enabled, id, nameOf(id),
            ItemExchangeDefinition.canTrade(id), guide, limit,
            bestBuy = buys.firstOrNull()?.price, bestSell = sells.firstOrNull()?.price,
            wanted = buys.sumOf { it.remaining.toLong() }, offered = sells.sumOf { it.remaining.toLong() },
            buyOffers = buys.size, sellOffers = sells.size,
            lastPrice = kept.lastOrNull()?.price,
            lastTrade = kept.lastOrNull()?.let { Instant.ofEpochMilli(it.time) },
            buyLevels = levels(buys), sellLevels = levels(sells),
            offers = ImmutableList.copyOf(
                (if (step == null) buys.take(MOST_OFFERS) + sells.take(MOST_OFFERS)
                else (if (step.first == OfferType.BUY) buys else sells).filter { it.price == step.second }
                    .take(MOST_OFFERS)).map(::listed)),
            trades = sum.trades, quantity = sum.quantity, value = sum.value,
            buyers = who { it.buyer }, sellers = who { it.seller },
            hourly = ImmutableList.copyOf(fills.groupBy { hourOf(it.time) }.map { (hour, of) ->
                val (buyerLast, sellerLast) = of.partition { it.sellWasFirst }
                PriceHour(Instant.ofEpochMilli(hour * HOUR), side(buyerLast), side(sellerLast))
            }),
            latest = latest(fills, start),
            since = recordedSince(start))
    }

    /**
     * What one bot does on the exchange.
     *
     * @param copy The offers of that bot.
     */
    fun bot(copy: ExchangeCopy, span: HistorySpan, bot: String, limits: List<UsedUpLimit>): ExchangeBotSnapshot {
        val now = copy.time.toEpochMilli()
        val start = now - Duration.ofHours(span.hours.toLong()).toMillis()
        val oldest = now - Duration.ofDays(DayFiles.KEPT_DAYS).toMillis()
        val kept = records.fillsOfBot(bot, oldest)
        val results = resultsOf(kept, bot, start).filterValues { it.bought > 0 || it.sold > 0 }
        val ended = records.offersOfBot(bot, oldest)
        val offers = copy.offers.sortedBy { it.slot }
        return ExchangeBotSnapshot(copy.time, span.hours, copy.enabled, bot,
            offers.isNotEmpty() || kept.isNotEmpty() || ended.isNotEmpty(), copy.taxOn,
            offers = ImmutableList.copyOf(offers.map {
                BotOffer(it.slot, it.type, it.itemId, nameOf(it.itemId), it.quantity, it.filled, it.price,
                    copy.guide[it.itemId] ?: 0, Instant.ofEpochMilli(it.placedAt), it.state,
                    it.state == OfferState.OPEN && bot in copy.paused, it.readyItems, it.readyCoins, it.tax)
            }),
            finished = ImmutableList.copyOf(ended.filter { it.time >= start }.takeLast(MOST_FINISHED).asReversed().map {
                EndedOffer(if (it.buying) OfferType.BUY else OfferType.SELL, it.item, nameOf(it.item),
                    it.quantity, it.filled, it.price, it.coins, it.tax, Instant.ofEpochMilli(it.placedAt),
                    Instant.ofEpochMilli(it.time), it.reason)
            }),
            moreFinished = records.hasMoreOffersOfBot(bot, start),
            earned = results.values.sumOf { it.earned }, spent = results.values.sumOf { it.spent },
            tax = results.values.sumOf { it.tax }, profit = results.values.sumOf { it.profit },
            items = ImmutableList.copyOf(results.map { (item, result) ->
                ItemResult(item, nameOf(item), result.bought, result.spent, result.sold, result.earned, result.resold,
                    result.profit)
            }.sortedWith(compareByDescending<ItemResult> { it.profit }.thenBy { it.name })),
            limits = ImmutableList.copyOf(limits.map {
                LimitSnapshot(it.itemId, nameOf(it.itemId), it.limit, it.bought, Instant.ofEpochMilli(it.resetsAt))
            }),
            since = recordedSince(start))
    }

    private fun hourOf(time: Long) = time / HOUR

    companion object {

        /** How many of the latest trades are listed. */
        const val MOST_LATEST = 40

        /** How many items and bots a ranking lists. */
        const val MOST_RANKED = 20

        /** How many buyers and sellers of one item are listed. */
        const val MOST_TRADERS = 10

        /** How many offers of each side of an item are listed, the best ones. */
        const val MOST_OFFERS = 200

        /** How many prices of each side of an item are listed, the best ones. */
        const val MOST_LEVELS = 200

        /** How many finished offers of a bot are listed, the newest ones. */
        const val MOST_FINISHED = 100

        private val HOUR = Duration.ofHours(1).toMillis()

        /** How long before a time a look at the market still tells how it was then. */
        private val MARKET_SLACK = Duration.ofHours(1)

        fun itemName(id: Int): String =
            ItemDefinition.ALL.get(id).map { it.name }.orElse("Item $id")
    }
}
