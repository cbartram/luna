package io.luna.game.model.item.economy

import api.bot.action.trading.BotExchangeRules
import engine.bot.coordinator.skill.ScriptFixtures
import engine.exchange.ExchangeEvent
import engine.exchange.ExchangeOffer
import engine.exchange.ExchangePrices
import engine.exchange.GrandExchange
import engine.exchange.OfferState
import engine.exchange.OfferType
import engine.exchange.OfferType.BUY
import engine.exchange.OfferType.SELL
import io.luna.game.model.World
import io.luna.game.model.def.ItemExchangeDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockConstruction
import java.io.File
import java.util.Optional
import java.util.Properties
import java.util.function.IntFunction
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * A small market that runs for three days in a few seconds: a real exchange and a real economy, and traders who price by
 * [BotExchangeRules] as bots do. It shows prices that slide or run away without a long test world.
 *
 * The figures are printed and written to `build/exchange-market.txt`. Inputs can be changed without a build with a
 * properties file that the environment variable `EXCHANGE_SIM` names, such as `glut.sellers=10`, `step=8`, `seed=2` or
 * `hours=720` for a longer run. `seller_step=50` makes a step down half of a step up, `wanted_buyer` and `glut_seller`
 * are the factors of the steps in percent, `pull` is the lean of a balanced price towards what the item usually costs,
 * `coupled=0` lets makers work and buy whatever it pays, and `cap_by_sale=0` caps a bid for a made item by the guide
 * prices of its materials, also while none are on sale.
 *
 * @author cbartram
 */
internal class ExchangeMarketSimulationTest {

    private val inputs = Properties().also { properties ->
        System.getenv("EXCHANGE_SIM")?.let { path -> File(path).reader().use { properties.load(it) } }
    }

    private fun input(name: String, default: Long): Long = inputs.getProperty(name)?.trim()?.toLong() ?: default

    private val step = input("step", 5)
    private val wait = input("wait", 60)
    private val limit = input("limit", 5).toInt()
    private val catchUp = input("catch_up", 6).toInt()
    private val share = input("share_percent", 25) / 100.0
    private val sellerStep = input("seller_step", 100) / 100.0
    private val wantedBuyer = input("wanted_buyer", 200) / 100.0
    private val glutSeller = input("glut_seller", 200) / 100.0
    private val pull = inputs.getProperty("pull")?.trim()?.toDouble() ?: BotExchangeRules.PULL
    private val coupled = input("coupled", 1) != 0L
    private val capBySale = input("cap_by_sale", 1) != 0L

    /**
     * One item and those who trade it.
     *
     * @property usual What it costs in a new world, which the safety limit and the price of the start go by.
     * @property want How many a buyer buys, again [rest] hours after it has them.
     * @property lot How many a seller gets every [period] hours.
     * @property stock What a seller has at the start.
     * @property shop What a shop asks that has any amount, or 0.
     * @property floor What a shop or alchemy pays.
     * @property material What it is made of and how many, which caps what a buyer pays.
     * @property pays If a seller only works while the price is at least what it takes, which differs between sellers from
     * [pays] to [paysMost] percent of the start price.
     * @property growth By how many percent more buyers there are after a day.
     * @property start The price at the start, if it is not [usual].
     * @property caps What the buyers pay at most whatever else holds, one after the other, such as cooks of different
     * levels for raw fish.
     * @property paced If a seller gets its next lot only [period] hours after it sold the last one, as a buyer buys again
     * after it has what it wanted, so that as much is sold as bought.
     */
    private class Scenario(
        val name: String, val itemId: Int, val usual: Long, val buyers: Int, val sellers: Int, val coins: Long,
        val want: Int, val rest: Int, val lot: Int, val period: Int, val stock: Int = 0, val shop: Long = 0,
        val floor: Long = 0, val material: Pair<Int, Int>? = null, val pays: Int = 0, val paysMost: Int = 0,
        val growth: Int = 0, val start: Long = usual, val caps: List<Long> = emptyList(),
        val paced: Boolean = false, val holds: Int = 0
    )

    private fun scenario(name: String, itemId: Int, usual: Long, buyers: Int, sellers: Int, coins: Long, want: Int,
                         rest: Int, lot: Int, period: Int, stock: Int = 0, shop: Long = 0, floor: Long = 0,
                         material: Pair<Int, Int>? = null, pays: Int = 0, paysMost: Int = 0, growth: Int = 0,
                         start: Long = usual, caps: List<Long> = emptyList(), paced: Boolean = false, holds: Int = 0) =
        Scenario(name, itemId, input("$name.usual", usual), input("$name.buyers", buyers.toLong()).toInt(),
            input("$name.sellers", sellers.toLong()).toInt(), input("$name.coins", coins),
            input("$name.want", want.toLong()).toInt(), input("$name.rest", rest.toLong()).toInt(),
            input("$name.lot", lot.toLong()).toInt(), input("$name.period", period.toLong()).toInt(),
            input("$name.stock", stock.toLong()).toInt(), input("$name.shop", shop), input("$name.floor", floor),
            material, input("$name.pays", pays.toLong()).toInt(),
            input("$name.pays_most", paysMost.toLong()).toInt(), growth, input("$name.start", start), caps, paced,
            input("$name.holds", holds.toLong()).toInt())

    private val scenarios = listOf(
        scenario("no-seller", PLATEBODY, 67_000, 12, 0, 1_000_000, 1, 8, 0, 1),
        scenario("rare-seller", HELM, 20_000, 14, 3, 600_000, 1, 8, 1, 3),
        *BALANCED.mapIndexed { index, itemId ->
            scenario("balanced-${index + 1}", itemId, 150, 15, 15, 200_000, 50, 4, 50, 4, paced = true)
        }.toTypedArray(),
        *BUSY.mapIndexed { index, itemId ->
            scenario("busy-${index + 1}", itemId, 300, 40, 40, 200_000, 50, 1, 50, 1, paced = true)
        }.toTypedArray(),
        scenario("glut", LOGS, 86, 8, 20, 50_000, 100, 4, 200, 2, stock = 2_000, floor = 2),
        scenario("shop-rune", AIR_RUNE, 5, 12, 12, 100_000, 500, 4, 500, 4, shop = 5, floor = 2, paced = true),
        scenario("few-shop", STEEL_AXE, 1_000, 12, 6, 100_000, 5, 4, 2, 4, shop = 1_200, holds = 2),
        scenario("scarce", MAPLE_LOGS, 32, 15, 4, 100_000, 100, 4, 100, 4),
        scenario("food", SHARK, 800, 20, 22, 500_000, 40, 2, 40, 3, pays = 80, paysMost = 200, growth = 50),
        scenario("made", SCIMITAR, 15_000, 10, 8, 500_000, 1, 8, 1, 4, material = BAR to 2, pays = 80,
            paysMost = 130),
        scenario("material", BAR, 5_000, 12, 8, 400_000, 4, 8, 4, 4, pays = 60, paysMost = 100),
        scenario("raw-shark", RAW_SHARK, 300, 18, 30, 200_000, 100, 2, 100, 3, stock = 85, pays = 55, paysMost = 85,
            start = 253, caps = listOf(231, 246, 301)),
        scenario("raw-swordfish", RAW_SWORDFISH, 200, 18, 30, 200_000, 100, 2, 100, 3, stock = 85, pays = 55,
            paysMost = 85, start = 158, caps = listOf(136, 156, 169))
    )

    private var tick = 0
    private val start = System.currentTimeMillis()
    private fun now() = start + tick * TICK

    private lateinit var economy: WorldEconomy
    private lateinit var exchange: GrandExchange
    private val trades = HashMap<Int, MutableList<Pair<Int, Int>>>()
    private val problems = LinkedHashSet<String>()

    private fun guide(itemId: Int) = economy.prices.getValue(itemId).price.roundToLong()

    private inner class Trader(val name: String, val of: Scenario, val buying: Boolean, val random: Random,
                               val joins: Int, val cap: Long = Long.MAX_VALUE) {
        val patience = random.nextDouble()
        val percent = step * (0.6 + 0.8 * random.nextDouble())
        val waits = (wait * MINUTE * (0.75 + 0.5 * random.nextDouble())).toLong()
        val takes = if (of.pays == 0) 0L else
            of.start * (of.pays + random.nextInt(of.paysMost - of.pays + 1)) / 100
        var next = joins + random.nextInt(6)
        var need = 0
        var needAt = joins + if (of.paced) random.nextInt(of.rest * HOUR) else 0
        var stock = if (buying) 0 else of.stock
        var workAt = joins + random.nextInt(of.period * HOUR)
        var memory: Long? = null
        var memoryUntil = 0L
        var coolUntil = 0L
        var held = 0L
        var seen = 0
        var traded = 0L

        fun act() {
            if (tick < joins) return
            // A smith only buys materials while what it makes of them pays for them.
            val product = scenarios.firstOrNull { it.material?.first == of.itemId }
            val pays = !coupled || product == null || guide(product.itemId) >= product.material!!.second * guide(of.itemId)
            if (buying && need == 0 && tick >= needAt && pays) need = of.want
            if (!buying && tick >= workAt) {
                workAt = tick + of.period * HOUR
                val room = if (of.paced) stock == 0 && exchange.offersOf(name).isEmpty() else
                    stock < maxOf(of.stock, 4 * of.lot)
                // A maker stops when its materials cost more than what it makes of them brings.
                val materials = of.material?.takeIf { coupled }?.let { guide(it.first) * it.second } ?: 0L
                if (paying() >= maxOf(takes, materials) && room) {
                    stock += of.lot
                }
            }
            if (tick < next) return
            next = tick + if (random.nextInt(20) == 0) 8 * HOUR else 2 + random.nextInt(4)
            collect()
            val offer = exchange.offersOf(name).firstOrNull { it.state == OfferState.OPEN }
            if (offer == null) begin() else review(offer)
            collect()
        }

        /** What a seller can expect to get: the guide price or what offers to buy pay, whichever is more. */
        private fun paying(): Long {
            val bids = exchange.offers().filter {
                it.itemId == of.itemId && it.type == BUY && it.state == OfferState.OPEN
            }.map { it.price }.sorted()
            return maxOf(guide(of.itemId), bids.getOrNull(bids.size / 2)?.toLong() ?: 0L)
        }

        private fun collect() {
            for (offer in exchange.offersOf(name)) {
                if (offer.readyItems == 0 && offer.readyCoins == 0L) continue
                if (offer.filled > 0) keep(offer.price.toLong(), 24)
                if (offer.type == BUY) need = (need - offer.readyItems).coerceAtLeast(0).also {
                    if (it == 0 && need > 0) needAt = tick + of.rest * HOUR
                } else stock += offer.readyItems
                exchange.collect(name, offer.id, offer.readyItems, offer.readyCoins)
                // The next lot of a paced seller takes its time from when the last one is sold.
                if (of.paced && !buying && offer.remaining == 0) workAt = tick + of.period * HOUR
            }
        }

        private fun keep(price: Long, hours: Int) {
            memory = price
            memoryUntil = now() + hours * 60 * MINUTE
        }

        private fun remembered() = memory?.takeIf { now() < memoryUntil }

        private fun demand(guide: Long): BotExchangeRules.Demand {
            fun units(type: OfferType, at: Long) = exchange.units(of.itemId, type, name, at.coerceAtLeast(1L))
            return BotExchangeRules.Demand(units(BUY, (guide + 1) / 2), units(SELL, guide * 2))
        }

        private fun shift(guide: Long, demand: BotExchangeRules.Demand, own: Int) =
            demand.shift(guide, of.usual, own, pull)

        private fun buyerFactor(market: BotExchangeRules.Market) =
            if (market == BotExchangeRules.Market.WANTED) wantedBuyer else market.buyer

        private fun sellerFactor(market: BotExchangeRules.Market) =
            if (market == BotExchangeRules.Market.GLUT) glutSeller else market.seller

        private fun within(guide: Long, price: Long) = price.coerceIn(
            minOf(guide, BotExchangeRules.floorOf(of.usual, limit)),
            maxOf(guide, BotExchangeRules.capOf(of.usual, limit)))

        private fun below(shop: Long) = (shop - maxOf(1L, shop * 5 / 100)).coerceAtLeast(1L)

        /** What the shop lets a price of [amount] pieces be at most, which is nothing if it holds fewer. */
        private fun shopCap(amount: Int) = if (of.shop > 0 && (of.holds == 0 || amount <= of.holds)) below(of.shop)
            else Long.MAX_VALUE

        /** How many of [amount] the bot can pay for at [price]. */
        private fun affordable(amount: Int, price: Long) =
            maxOf(1L, minOf(amount.toLong(), itemLimit() / price.coerceAtLeast(1L))).toInt()

        private fun itemLimit() = BotExchangeRules.share(of.coins, share)

        private fun most(guide: Long, amount: Int): Long {
            val making = of.material?.let { (item, amount) ->
                if (!capBySale) return@let guide(item) * amount
                val sale = exchange.depth(item, SELL, name, Long.MAX_VALUE, amount)
                if (sale == null || sale.quantity < amount) Long.MAX_VALUE else
                    sale.levels.sumOf { level -> level.price.toLong() * level.quantity }
            } ?: Long.MAX_VALUE
            return minOf(within(guide, Int.MAX_VALUE.toLong()), making, shopCap(amount), itemLimit(), cap)
                .coerceAtLeast(1L)
        }

        private fun lowest(guide: Long, amount: Int) =
            maxOf(of.floor, minOf(within(guide, 1L), shopCap(amount)), 1L)

        private fun sellerMeeting(guide: Long, price: Long, most: Long, next: Long, quantity: Int): Int? {
            val top = minOf(maxOf(within(guide, (guide * 1.1).roundToLong()), next), most)
            return if (top <= price) null else BotExchangeRules.meetsSeller(
                exchange.depth(of.itemId, SELL, name, top, quantity), price, quantity)
        }

        private fun buyerMeeting(guide: Long, price: Long, next: Long, quantity: Int): Int? {
            val least = maxOf(minOf(within(guide, (guide * 0.9).roundToLong()), next), of.floor, 1L)
            return if (least >= price) null else BotExchangeRules.meetsBuyer(
                exchange.depth(of.itemId, BUY, name, least, quantity), price, quantity)
        }

        private fun begin() {
            val guide = guide(of.itemId)
            if (buying) {
                if (need == 0 || now() < coolUntil) return
                val demand = demand(guide)
                val shift = shift(guide, demand, need)
                val wanted = remembered() ?: (guide * (100 - 10 * patience + shift) / 100).roundToLong()
                val most = minOf(most(guide, affordable(need, wanted)), demand.bidLimit(guide, need, shift))
                val first = minOf(within(guide, wanted), most)
                val meant = minOf(need.toLong(), itemLimit() / first).toInt()
                if (meant < 1) return
                val price = sellerMeeting(guide, first, most, first, meant)?.toLong() ?: first
                // No bot offers less than sellers take.
                if (price < maxOf(minOf(guide, BotExchangeRules.floorOf(of.usual, limit)), of.floor)) return
                place(BUY, minOf(need.toLong(), itemLimit() / price).toInt(), price)
            } else {
                if (stock == 0 || now() < coolUntil) return
                val demand = demand(guide)
                val shift = shift(guide, demand, stock)
                val wanted = remembered() ?: run {
                    val scarce = if (demand.market(stock) == BotExchangeRules.Market.WANTED)
                        BotExchangeRules.SCARCE_PERCENT else 0.0
                    (guide * (100 + 10 * patience + scarce + shift) / 100).roundToLong()
                }
                val shop = shopCap(stock)
                val banded = maxOf(within(guide, wanted), demand.askLimit(guide, stock, shift))
                val asked = maxOf(minOf(banded, shop), of.floor, 1L)
                place(SELL, stock, buyerMeeting(guide, asked, asked, stock)?.toLong() ?: asked)
            }
        }

        private fun review(offer: ExchangeOffer) {
            val guide = guide(of.itemId)
            val price = offer.price.toLong()
            if (offer.filled > seen) {
                seen = offer.filled
                traded = now()
                held = now()
            }
            val moved = maxOf(offer.placedAt, held)
            val steps = BotExchangeRules.steps(now() - moved, waits, catchUp)
            val demand = demand(guide)
            val shift = shift(guide, demand, offer.remaining)
            if (buying) {
                val most = minOf(most(guide, affordable(offer.remaining, price)),
                    demand.bidLimit(guide, offer.remaining, shift))
                val next = minOf(if (steps == 0) price else BotExchangeRules.raise(price, percent,
                    buyerFactor(demand.market(offer.remaining)), steps), most)
                val met = sellerMeeting(guide, price, most, next, offer.remaining)
                if (met == null && steps == 0) return
                if (met == null && price >= most) {
                    if (now() - moved >= 24 * 60 * MINUTE) {
                        end(offer)
                        keep(price, 24 * 7)
                        coolUntil = now() + 2 * 60 * MINUTE
                    }
                    return
                }
                val to = met?.toLong() ?: next
                end(offer)
                keep(to, 24 * 7)
                place(BUY, minOf(offer.remaining.toLong(), itemLimit() / to).toInt(), to)
            } else {
                val lowest = lowest(guide, offer.remaining)
                val factor = if (steps == 0) 0.0 else sellerFactor(demand.market(offer.remaining))
                val band = minOf(demand.askLimit(guide, offer.remaining, shift), price)
                val next = if (factor <= 0.0) price else
                    maxOf(lowest, band, BotExchangeRules.lower(price, percent * sellerStep, factor, steps))
                val met = buyerMeeting(guide, price, next, offer.remaining)
                if (met == null && steps == 0) return
                if (met == null && factor <= 0.0) {
                    held = now()
                    return
                }
                if (met == null && price <= lowest) {
                    end(offer)
                    coolUntil = now() + 2 * 60 * MINUTE
                    return
                }
                if (met == null && next >= price) {
                    if (now() - maxOf(offer.placedAt, traded) >= 24 * 60 * MINUTE) {
                        end(offer)
                        coolUntil = now() + 2 * 60 * MINUTE
                    } else held = now()
                    return
                }
                val to = met?.toLong() ?: next
                end(offer)
                keep(to, 24 * 7)
                place(SELL, stock, to)
            }
        }

        private fun end(offer: ExchangeOffer) {
            exchange.abort(name, offer.id)
            collect()
        }

        private fun place(type: OfferType, quantity: Int, price: Long) {
            // Like a bot at the desks, no offer is placed that is worth too little. Its price is kept.
            if (quantity < 1 || type == BUY && quantity * price < 25) return
            val guide = guide(of.itemId)
            // The limits in plain numbers, so that a wrong rule does not check itself.
            if (price < minOf(guide, of.usual / 5) || price > maxOf(guide, of.usual * 5)) {
                problems += "${of.name}: a price of $price is more than five times off the usual ${of.usual}"
            }
            if (type == BUY && price > guide * 2) {
                problems += "${of.name}: a bid of $price is over twice the guide price of $guide"
            }
            if (type == BUY && price * quantity > of.coins / 4) {
                problems += "${of.name}: $quantity at $price is more than a quarter of the coins"
            }
            if (type == BUY && price > cap) problems += "${of.name}: a cook paid $price over its $cap"
            if (type == SELL && price < of.floor) problems += "${of.name}: sold for less than a shop pays"
            if (of.shop > 0 && (of.holds == 0 || quantity <= of.holds) && price > of.shop) problems += "${of.name}: a price of $price is above the shop"
            seen = 0
            held = 0
            traded = 0
            val result = exchange.place(name, type, of.itemId, quantity, price.toInt())
            check(result is GrandExchange.PlaceResult.Placed) { "${of.name}: $result for $quantity at $price" }
            if (type == SELL) stock -= quantity
        }
    }

    /** The figures of one item at one time. */
    private data class Figures(val guide: Long, val bid: Long?, val ask: Long?, val trade: Long?, val wanted: Long,
                               val offered: Long)

    private fun figures(of: Scenario): Figures {
        val open = exchange.offers().filter { it.itemId == of.itemId && it.state == OfferState.OPEN }
        fun median(prices: List<Int>) = prices.sorted().getOrNull(prices.size / 2)?.toLong()
        val lately = trades[of.itemId].orEmpty().filter { it.first > tick - 6 * HOUR }.map { it.second }
        return Figures(guide(of.itemId), median(open.filter { it.type == BUY }.map { it.price }),
            median(open.filter { it.type == SELL }.map { it.price }), median(lately),
            open.filter { it.type == BUY }.sumOf { it.remaining.toLong() },
            open.filter { it.type == SELL }.sumOf { it.remaining.toLong() })
    }

    @Test
    fun pricesFollowSupplyAndDemandAndDoNotSlideOrRunAway() {
        ScriptFixtures.initialize()
        economy = WorldEconomy(mock(World::class.java, RETURNS_DEEP_STUBS), ::now)
        // Buy limits as in the game, so that offers fill in parts.
        val limits = scenarios.associate { it.itemId to ItemExchangeDefinition(it.itemId, it.want * 4,
            Optional.empty(), false) }
        exchange = GrandExchange(8, 7, { now() }, { true }, IntFunction { limits[it] })
        exchange.addUnsavedListener { event ->
            ExchangePrices.heard(economy, event)
            if (event is ExchangeEvent.Traded) {
                trades.getOrPut(event.trade.itemId) { ArrayList() } += tick to event.trade.price
            }
        }
        for (of in scenarios) {
            economy.prices[of.itemId] = ItemPriceData(of.itemId, of.start.toDouble(), of.start.toDouble(), 1_000, 0)
        }
        val random = Random(input("seed", 1))
        val traders = scenarios.flatMap { of ->
            val later = of.buyers * of.growth / 100
            (1..of.buyers).map {
                val cap = if (of.caps.isEmpty()) Long.MAX_VALUE else of.caps[it % of.caps.size]
                Trader("${of.name}-b$it", of, true, Random(random.nextLong()), 0, cap)
            } +
                (1..later).map { Trader("${of.name}-l$it", of, true, Random(random.nextLong()), 24 * HOUR) } +
                (1..of.sellers).map { Trader("${of.name}-s$it", of, false, Random(random.nextLong()), 0) }
        }
        val hours = input("hours", 72).toInt().coerceAtLeast(72)
        val marks = listOf(1, 6, 24, 72, hours).distinct()
        val history = HashMap<String, MutableList<Long>>()
        val at = HashMap<Pair<String, Int>, Figures>()
        val lowest = HashMap<String, Long>()
        val highest = HashMap<String, Long>()
        mockConstruction(BatchPriceHistorySqlTask::class.java).use {
            mockConstruction(BatchPriceUpdateSqlTask::class.java).use {
                while (tick <= hours * HOUR) {
                    traders.forEach { it.act() }
                    economy.runOneIteration()
                    for (of in scenarios) {
                        history.getOrPut(of.name) { ArrayList() } += guide(of.itemId)
                        lowest.merge(of.name, guide(of.itemId), ::minOf)
                        highest.merge(of.name, guide(of.itemId), ::maxOf)
                    }
                    if (tick % HOUR == 0 && tick / HOUR in marks) {
                        for (of in scenarios) at[of.name to tick / HOUR] = figures(of)
                    }
                    tick++
                }
            }
        }
        tick--
        report(marks, at, lowest, highest, traders, history)

        fun of(name: String) = scenarios.single { it.name == name }
        fun figure(name: String, hour: Int) = at.getValue(name to hour)
        /** The mean guide price of the hours from [from] up to [to]. */
        fun mean(name: String, from: Int, to: Int) =
            history.getValue(name).subList(from * HOUR, to * HOUR).average()
        fun check(holds: Boolean, what: String) {
            if (!holds) problems += what
        }
        for (name in listOf("raw-shark", "raw-swordfish")) {
            val fish = of(name)
            val traded = trades[fish.itemId].orEmpty()
            check(traded.any { it.first <= 6 * HOUR }, "$name: no cook bought within six hours")
            check(traded.all { it.second <= fish.caps.max() }, "$name: a fish sold for more than any cook pays")
            val price = mean(name, 48, 72)
            check(price >= fish.start * 0.55 && price <= fish.caps.max(),
                "$name: the price of $price does not pay both fishers and cooks")
        }
        check(figure("no-seller", 24).bid.orZero() >= of("no-seller").usual * 1.3, "no-seller: bids did not rise")
        check(figure("rare-seller", 72).guide > of("rare-seller").usual * 1.1, "rare-seller: the guide did not rise")
        check(figure("glut", 24).ask.orZero() <= of("glut").usual / 2, "glut: asks did not halve in a day")
        check(figure("glut", 72).guide < of("glut").usual * 0.7, "glut: the guide did not fall")
        for (of in scenarios.filter { it.paced && it.shop == 0L }) {
            val low = lowest.getValue(of.name).toDouble() / of.usual
            val high = highest.getValue(of.name).toDouble() / of.usual
            check(low >= 2.0 / 3 && high <= 1.5, "${of.name}: in balance, but went from $low to $high of the start")
        }
        // A shop with a few pieces only holds down the bids for as few.
        check((trades[STEEL_AXE].orEmpty().maxOfOrNull { it.second } ?: 0) > 0, "few-shop: nothing traded")
        check(lowest.getValue("shop-rune") >= 4 && highest.getValue("shop-rune") <= 6, "shop-rune: the guide moved")
        check(figure("scarce", 72).guide > of("scarce").usual * 1.3, "scarce: the guide did not rise")
        val food = history.getValue("food").subList(24 * HOUR, hours * HOUR)
        val usual = food.average()
        check(food.all { it >= usual * 2 / 3 && it <= usual * 4 / 3 },
            "food: swung from ${food.min()} to ${food.max()} around $usual")
        check(mean("food", 60, 72) >= of("food").start * 1.25, "food: the price did not rise above its start")
        File("build/exchange-market.txt").appendText("\n" + problems.joinToString("\n"))
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    private fun Long?.orZero() = this ?: 0L

    private fun report(marks: List<Int>, at: Map<Pair<String, Int>, Figures>, lowest: Map<String, Long>,
                       highest: Map<String, Long>, traders: List<Trader>, history: Map<String, List<Long>>) {
        val lines = ArrayList<String>()
        lines += "item | " + marks.joinToString(" | ") { "${it}h guide/bid/ask/trade" } +
            " | low..high | trades | wanted | offered | coins held"
        for (of in scenarios) {
            val open = exchange.offers().filter { it.itemId == of.itemId && it.state == OfferState.OPEN }
            val cells = marks.joinToString(" | ") { hour ->
                val it = at.getValue(of.name to hour)
                "${it.guide}/${it.bid ?: "-"}/${it.ask ?: "-"}/${it.trade ?: "-"}"
            }
            lines += "${of.name} | $cells | ${lowest[of.name]}..${highest[of.name]} | " +
                "${trades[of.itemId]?.size ?: 0} | " +
                "${open.filter { it.type == BUY }.sumOf { it.remaining.toLong() }} | " +
                "${open.filter { it.type == SELL }.sumOf { it.remaining.toLong() }} | " +
                "${open.sumOf { it.heldCoins }}"
        }
        for (name in listOf("made", "material")) {
            lines += "trace $name wanted/offered: " +
                marks.joinToString(" | ") { "${it}h ${at.getValue(name to it).wanted}/${at.getValue(name to it).offered}" }
        }
        lines += "food mean guide: " + history.getValue("food").chunked(12 * HOUR)
            .joinToString(" ") { it.average().toLong().toString() }
        lines += "${traders.size} traders, step $step, wait $wait, limit $limit, catch up $catchUp, share $share"
        lines.forEach(::println)
        File("build/exchange-market.txt").writeText(lines.joinToString("\n"))
    }

    /** What a bot sees of an item costs one walk through its offers, which has to stay short in a busy book. */
    @Test
    fun aLookAtABusyItemIsShort() {
        val exchange = GrandExchange(8, 7, { start }, { true }, IntFunction { null })
        repeat(600) { exchange.place("buyer${it / 8}", BUY, LOGS, 10, 50 + it % 40) }
        repeat(3_500) { exchange.place("seller${it / 8}", SELL, LOGS, 10, 100 + it % 60) }
        var units = 0L
        fun look() {
            units += exchange.units(LOGS, BUY, "nobody", 40)
            units += exchange.units(LOGS, SELL, "nobody", 200)
        }
        assertEquals(exchange.depth(LOGS, SELL, "seller0", 130)?.levels?.sumOf { it.quantity.toLong() },
            exchange.units(LOGS, SELL, "seller0", 130))
        repeat(2_000) { look() }
        val from = System.nanoTime()
        repeat(2_000) { look() }
        val millis = (System.nanoTime() - from) / 2_000 / 1_000_000.0

        println("a look at 600 buy and 3500 sell offers takes $millis ms")
        File("build/exchange-look.txt").writeText("$millis ms, ${units / 4_000} units")
        assertTrue(millis < 2.0, "$millis ms")
    }

    private companion object {
        const val MINUTE = 60_000L
        const val TICK = 10 * MINUTE
        const val HOUR = 6
        const val PLATEBODY = 1127
        const val HELM = 1163
        const val LOBSTER = 379
        const val SWORDFISH = 373
        const val LOGS = 1511
        const val AIR_RUNE = 556
        const val MAPLE_LOGS = 1517
        const val SHARK = 385
        const val SCIMITAR = 1333
        const val BAR = 2363
        const val STEEL_AXE = 1353
        const val RAW_SHARK = 383
        const val RAW_SWORDFISH = 371
        val BALANCED = listOf(LOBSTER, 1351, 1355, 1357)
        val BUSY = listOf(SWORDFISH, 1359, 1361)
    }
}
