package api.bot.action.trading

import api.bot.script.AlchemyWorth
import api.attr.Attr
import api.bot.action.BotExchangeActionHandler
import api.bot.action.BotExchangeStock
import api.bot.action.incomingAmount
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import engine.controllers.Controllers.inWilderness
import engine.exchange.OfferState
import engine.exchange.OfferType
import game.content.bankPin.bankPin
import io.luna.Luna
import io.luna.game.model.EntityState
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.item.Item
import api.predef.*
import api.predef.ext.totalItemAmount
import io.luna.game.model.mob.bot.Bot
import java.lang.ref.WeakReference

/**
 * Decides when a bot visits the Grand Exchange, what it offers to sell there and for how much. What it offers to buy and
 * which buy offers it ends is up to [BotExchangeBuying].
 *
 * A bot goes when one of its selling visits falls to the exchange, see [plan]. Selling visits are rare for many bots, so
 * between two activities a bot also looks now and then if it has something to do there, see [errand]. One visit does all
 * of it: it ends and changes offers, sells, and keeps at least [BOTH_SLOTS] of its slots for each side that it has
 * something for. An open offer that is due for another price is a reason to go, like one that is over.
 *
 * What a bot can spare is what [BotTradeManager.computeOfferItems] says, less what [BotExchangeKeep] holds back.
 * Merchants only offer spare stock of their specialty, see [BotExchangeMerchant]. There is at most one open sale of an
 * item, so what a bot gathers while one is open waits for its end.
 *
 * Nothing here draws a random number or looks at what a bot owns while the exchange is closed to it.
 *
 * @author cbartram
 */
object BotExchangeSelling {

    /** One offer that a bot means to place. */
    data class Lot(val itemId: Int, val quantity: Int, val price: Int, val guide: Long, val spare: Int) {
        val worth: Long get() = quantity.toLong() * price
    }

    /**
     * What one visit does: the lots it sells, the offers to buy that it places and the ones it ends.
     *
     * @property atOnce If it only sells what somebody buys right now, so that no lot waits for a buyer.
     */
    data class Visit(val sales: List<Lot> = emptyList(), val buys: List<BotExchangeBuying.Bid> = emptyList(),
                     val endings: List<BotExchangeBuying.Ending> = emptyList(), val atOnce: Boolean = false) {
        fun isEmpty(): Boolean = sales.isEmpty() && buys.isEmpty() && endings.isEmpty()
        fun isNotEmpty(): Boolean = !isEmpty()
    }

    /** How many slots each side gets at least, when the bot has something for it. */
    private const val BOTH_SLOTS = 2

    /** The least time between the starts of two visits of one world, so that bots do not all set off together. */
    private const val START_GAP_MILLIS = 1_000L

    /** How long a bot waits after a visit, and after one that did not work out, both plus up to half of it. */
    private const val VISIT_MILLIS = 20 * 60_000L
    private const val FAILED_MILLIS = 30 * 60_000L

    /** How long a bot with nothing to offer is not looked at again. */
    private const val EMPTY_MILLIS = 5 * 60_000L

    /** How long before its logout a bot begins no errand. */
    private const val LOGOUT_MARGIN_MILLIS = 10 * 60_000L

    /** Over how long the first errands of bots are spread, counted from when each bot is first free for one. */
    private const val ERRAND_SPREAD_MILLIS = 5 * 60_000L

    private var Bot.nextExchangeVisit by Attr.long()
    private var Bot.nextExchangeErrand by Attr.long()

    /** The world of [nextStart], the earliest time at which its next visit can start. */
    private var startWorld = WeakReference<World>(null)
    private var nextStart = 0L

    /** How many visits of one world are worked out in one tick at most, since each takes a while. */
    private const val CHOICES = 3

    private var choiceWorld = WeakReference<World>(null)
    private var choiceTick = 0L
    private var choices = 0

    /**
     * A visit to the exchange that takes the place of a trip to a market and starts now, or an empty one if the trip is
     * made. A selling visit is also empty when the bot has nothing to sell there.
     *
     * @param share The part of the selling visits that goes to the exchange.
     * @param roll A number from 0 up to 1 that decides about this visit.
     * @param buyShare The part of its coins that a bot can have in buy offers.
     * @param short If the bot is short of coins. Then it only sells what somebody there buys right now, and ends its offers
     * to buy.
     * @param cash If the visit is only made for the coins that it brings at once. It then does nothing else, unless the
     * bot is [short].
     */
    fun plan(bot: Bot, now: Long = System.currentTimeMillis(),
             share: () -> Double = { Luna.settings().exchange().botShare() },
             roll: () -> Double = Math::random,
             buyShare: () -> Double = { Luna.settings().exchange().botBuyShare() },
             selling: Boolean = true, short: Boolean = false, cash: Boolean = false): Visit {
        val part = partFor(bot, share)
        // Also no visit for a share that is no number.
        if (!(part > 0.0)) return Visit()
        if (now < bot.nextExchangeVisit) {
            bot.log("Grand Exchange: going by hand, the next visit is not due for " +
                "${(bot.nextExchangeVisit - now) / 1_000}s.")
            return Visit()
        }
        if (!mayChoose(bot)) return Visit()
        if (roll() >= part) {
            bot.log("Grand Exchange: going by hand this time.")
            return Visit()
        }
        if (now < startAfter(bot)) {
            bot.log("Grand Exchange: going by hand, another bot has just set off for the desks.")
            return Visit()
        }
        return choose(bot, now, buyShare, selling, short, buying = !selling, cash)
    }

    /**
     * The visit that a bot makes by itself, between two activities or from a bank, or an empty one. It looks about twice
     * an hour, and goes with the chance of [share].
     *
     * @param short If the bot is short of coins. Then it only goes for the offers that it has: to end those to buy that
     * hold coins, and to change or end those to sell. While it is there it also sells what somebody buys right now.
     */
    fun errand(bot: Bot, now: Long = System.currentTimeMillis(),
               share: () -> Double = { Luna.settings().exchange().botShare() },
               roll: () -> Double = Math::random,
               buyShare: () -> Double = { Luna.settings().exchange().botBuyShare() },
               short: Boolean = false): Visit {
        val part = partFor(bot, share)
        if (!(part > 0.0)) return Visit()
        if (bot.nextExchangeErrand == 0L) {
            bot.nextExchangeErrand = now + Math.floorMod(bot.usernameHash, ERRAND_SPREAD_MILLIS)
        }
        if (now < bot.nextExchangeErrand || now < bot.nextExchangeVisit || leavingSoon(bot, now)) return Visit()
        // A bot that is short of coins has nothing to do there without offers.
        if (short && BotExchangeStock.offers(bot).isEmpty()) {
            bot.nextExchangeErrand = now + EMPTY_MILLIS
            return Visit()
        }
        // Nothing is decided while another bot has just set off, or while enough others are being looked at: it asks
        // again the next time.
        if (now < startAfter(bot) || !mayChoose(bot)) return Visit()
        if (!short && roll() >= part) {
            bot.log("Grand Exchange: no errand to the desks this time.")
            bot.nextExchangeErrand = now + VISIT_MILLIS
            return Visit()
        }
        val visit = choose(bot, now, buyShare, short = short)
        bot.nextExchangeErrand = now + if (visit.isEmpty()) EMPTY_MILLIS else VISIT_MILLIS
        return visit
    }

    /**
     * If a bot can set off for the desks now on a trip that [errand] does not choose: it has no PIN, does not log out
     * soon, and no other bot has just set off. Whoever sets off then calls [claimStart].
     */
    internal fun mayStart(bot: Bot, now: Long = System.currentTimeMillis()): Boolean =
        bot.bankPin.isEmpty() && !leavingSoon(bot, now) && now >= startAfter(bot) && mayChoose(bot)

    /** If another visit of the world of this bot can be worked out in this tick. */
    private fun mayChoose(bot: Bot): Boolean {
        val tick = bot.world.currentTick
        if (choiceWorld.get() !== bot.world || choiceTick != tick) {
            choiceWorld = WeakReference(bot.world)
            choiceTick = tick
            choices = 0
        }
        return choices < CHOICES
    }

    /** A visit of this bot sets off now, so the next one of this world waits a moment. */
    fun claimStart(bot: Bot, now: Long = System.currentTimeMillis()) {
        startAfter(bot)
        nextStart = now + START_GAP_MILLIS
    }

    /** The earliest time at which the next visit of the world of this bot can start. */
    private fun startAfter(bot: Bot): Long {
        if (startWorld.get() !== bot.world) {
            startWorld = WeakReference(bot.world)
            nextStart = 0L
        }
        return nextStart
    }

    internal fun leavingSoon(bot: Bot, now: Long): Boolean {
        val logout = bot.world.botManager?.scheduleService?.getLogoutRequest(bot.usernameHash) ?: return false
        return logout.toEpochMilli() - now < LOGOUT_MARGIN_MILLIS
    }

    /** The share that counts for this bot, which is 0 if it does not sell on the exchange now. */
    private fun partFor(bot: Bot, share: () -> Double): Double {
        if (!BotExchangeStock.usable(bot) || bot.bankPin.isNotEmpty() ||
            bot.state != EntityState.ACTIVE || bot.inWilderness()) return 0.0
        return share()
    }

    /**
     * The visit of a bot that wants to go now.
     *
     * @param selling If this is a selling visit. It is then empty unless it has something to sell or an offer to sell to
     * change, and it takes at least one free slot for what is new.
     * @param buying If this is a trip to buy. It is then empty unless it has something to offer for.
     * @param short If the bot is short of coins. It then offers nothing that would have to wait for a buyer.
     * @param cash If the visit is made for coins alone. It is then empty unless somebody buys something right now.
     */
    private fun choose(bot: Bot, now: Long, buyShare: () -> Double, selling: Boolean = false,
                       short: Boolean = false, buying: Boolean = false, cash: Boolean = false): Visit {
        val atOnce = short || cash
        choices++
        // An order that was cut off is settled first. Its item is left out, also if its offer has finished since.
        val answered = BotExchangeActionHandler(bot, bot.actionHandler).settleSavedOrder()
        val except = setOfNotNull(answered?.itemId)
        BotExchangeBuying.prune(bot)
        if (BotExchangeMerchant.trades(bot)) BotExchangeMerchant.settle(bot)
        // What the bot shops for takes a while to work out, so it is done once for all that asks.
        val purchases by lazy { BotTradeIntentions.purchases(bot, now) }
        val sold = if (cash) emptyList() else endings(bot, now) { purchases }
        val spare by lazy { lots(bot, most = Int.MAX_VALUE, except = except, atOnce = atOnce) }
        // Nothing else is worked out, and no wait is set for the errands, when a selling visit has nothing to do.
        if (selling && sold.isEmpty() && spare.isEmpty()) {
            bot.log("Grand Exchange: selling by hand, nothing to spare that it takes.")
            return Visit()
        }
        val bought = if (cash && !short) emptyList() else BotExchangeBuying.endings(bot, short, now)
        // A buying trip is only made for an offer to buy, so nothing else is worked out without one.
        if (buying && bought.none { it.bid != null } &&
            BotExchangeBuying.bids(bot, 1, except, now, buyShare(), purchases = { purchases }).isEmpty()) {
            return Visit()
        }
        val endings = bought + sold
        val ended = endings.mapTo(HashSet()) { it.offerId }
        // What takes the place of an ended offer goes first, since its slot and goods are its own.
        val moved = endings.mapNotNull { it.sale }
        val raised = endings.mapNotNull { it.bid }
        // The visit collects what has ended, so only the offers that stay take up slots.
        val staying = BotExchangeStock.offers(bot).filter { it.state == OfferState.OPEN && it.id !in ended }
        // A slot stays for each item that the bot works for.
        val free = (minOf(SLOTS, Luna.settings().exchange().slots()) - staying.size - moved.size - raised.size -
            BotExchangeOrders.held(bot)).coerceAtLeast(0)
        val lots = if (free < 1) emptyList() else spare
        val bids = if (atOnce) emptyList() else BotExchangeBuying.bids(bot, free, except + lots.map { it.itemId }, now,
            buyShare(), purchases = { purchases })
        val buys = staying.count { it.type == OfferType.BUY }
        val onSale = staying.size - buys + moved.size
        var forBuys = (minOf(BOTH_SLOTS, buys + raised.size + bids.size) - buys - raised.size).coerceAtLeast(0)
        if (selling && moved.isEmpty()) forBuys = forBuys.coerceAtMost((free - 1).coerceAtLeast(0))
        val forSales = (minOf(BOTH_SLOTS, onSale + lots.size) - onSale).coerceAtLeast(0)
        val sales = lots.take(minOf(free, maxOf(free - forBuys, forSales)))
        val visit = Visit(moved + sales, raised + bids.take(free - sales.size), endings, atOnce)
        if (visit.isEmpty()) {
            bot.log("Grand Exchange: not going, " + if (free < 1) "all offer slots are in use." else
                "nothing to spare that it takes and that is worth ${Luna.settings().exchange().botMinOffer()} " +
                    "coins, nothing to offer for and no offer to change.")
            wait(bot, now, EMPTY_MILLIS)
        }
        return visit
    }

    /**
     * The open sales of the bot that it ends at its next visit: those that are due for a lower price, which it places
     * again, those that are at their lowest, and those of goods that it has none of and wants by now.
     */
    fun endings(bot: Bot, now: Long = System.currentTimeMillis(),
                purchases: () -> List<WantedItemDefinition> = { BotTradeIntentions.purchases(bot, now) }
    ): List<BotExchangeBuying.Ending> {
        val sales = BotExchangeStock.offers(bot).filter { it.type == OfferType.SELL && it.state == OfferState.OPEN }
        if (sales.isEmpty()) return emptyList()
        val time = bot.world.exchange?.now() ?: return emptyList()
        val wanted by lazy { purchases().mapTo(HashSet()) { it.id } }
        return sales.sortedBy { it.id }.mapNotNull { offer ->
            val id = offer.itemId
            fun ending(why: String, givesUp: Boolean, sale: Lot? = null) =
                BotExchangeBuying.Ending(offer.id, id, why, givesUp, OfferType.SELL, sale)
            // Only a bot with none left: one that kept some of the item still has what it wants to have at hand.
            if (bot.totalItemAmount(id) == 0 && id in wanted) {
                return@mapNotNull ending("it has none left and wants some", false)
            }
            val guide = bot.world.economy.peekPrice(id)
            if (guide < 1) return@mapNotNull null
            val due = BotExchangePricing.due(bot, offer, time)
            val floor = BotExchangePricing.saleFloor(bot, id)
            val shop = BotExchangePricing.shopAsks(bot, id, offer.remaining)?.let(BotExchangePricing::below)
                ?: Long.MAX_VALUE
            val lowest = maxOf(floor, minOf(BotExchangePricing.lowest(bot, id, guide), shop))
            val demand = if (due) BotExchangePricing.demand(bot, id, guide) else null
            val factor = demand?.market(offer.remaining)?.seller ?: 0.0
            val band = demand?.askLimit(guide, offer.remaining,
                BotExchangePricing.shift(bot, id, guide, demand, offer.remaining)) ?: 1L
            val next = if (factor <= 0.0) offer.price.toLong() else maxOf(lowest, minOf(band, offer.price.toLong()),
                BotExchangeRules.lower(offer.price.toLong(), BotExchangePricing.stepPercent(bot, id), factor,
                    BotExchangePricing.steps(bot, offer, time)))
            BotExchangeBook.saleMeeting(bot, id, guide, offer.price, offer.remaining, next)?.let { met ->
                val lot = Lot(id, Int.MAX_VALUE / met, met, guide, offer.remaining)
                return@mapNotNull ending("somebody pays $met coins for it now (guide $guide)", false, lot)
            }
            if (!due) return@mapNotNull null
            // While more is wanted than is for sale, a seller waits for the buyers to come up.
            if (factor <= 0.0) {
                BotExchangePricing.hold(bot, offer, time)
                return@mapNotNull null
            }
            val minutes = (time - BotExchangePricing.movedAt(bot, offer, time)) / 60_000
            if (offer.price <= lowest) {
                return@mapNotNull ending("nobody has bought any for $minutes minutes, and $lowest coins is the " +
                    "least it takes (guide $guide, a shop or alchemy brings $floor)", true)
            }
            // A balanced item stays at the edge of its band, for as long as an offer to buy stays at its most.
            if (next >= offer.price) {
                // A merchant does not wait there.
                if (BotExchangeMerchant.trades(bot) ||
                    time - BotExchangePricing.standingSince(bot, offer, time) >= BotExchangeBuying.AT_MOST_MILLIS) {
                    return@mapNotNull ending("nobody has bought any for $minutes minutes, and it goes no lower " +
                        "while as much is wanted as is for sale (guide $guide)", true)
                }
                BotExchangePricing.hold(bot, offer, time)
                return@mapNotNull null
            }
            val price = next.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
            // All that it can spare by then goes into the new offer.
            val lot = Lot(id, Int.MAX_VALUE / price, price, guide, offer.remaining)
            ending("nobody has bought any for $minutes minutes (guide $guide)", false, lot)
        }
    }

    /**
     * The lots that the bot can offer now, the most valuable first, at most [most] and none of the items [except]. With
     * [atOnce] these are only as many of each as somebody buys right now.
     *
     * A lot is worth at least [minimum]. One that somebody buys right now takes up no slot, so it only has to be worth as
     * much as a buy offer.
     */
    fun lots(bot: Bot, minimum: Int = Luna.settings().exchange().botMinOffer(),
             most: Int = (freeSlots(bot) - BotExchangeOrders.held(bot)).coerceAtLeast(0),
             except: Set<Int> = emptySet(), atOnce: Boolean = false): List<Lot> {
        val offers = BotExchangeStock.offers(bot)
        if (most < 1) return emptyList()
        // An open offer of either kind leaves its item out: the bot does not sell what it offers to buy.
        val listed = offers.filter { it.state == OfferState.OPEN }.mapTo(HashSet()) { it.itemId }
        listed += except
        listed += BotExchangeBuying.unsold(bot)
        val reserve = BotExchangeKeep.reserve(bot)
        val soldNow = minOf(minimum, Luna.settings().exchange().botMinBid())
        val offerable = if (BotExchangeMerchant.trades(bot)) BotExchangeMerchant.offerable(bot) else
            BotTradeManager.computeOfferItems(bot, BotTradePrice.EXACT, BotTradePurpose.SELL)
        return offerable.mapNotNull { quote ->
            val id = quote.item.id
            val item = ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)
            if (item in listed || !ItemExchangeDefinition.canTrade(id) || bot.incomingAmount(id) > 0) {
                return@mapNotNull null
            }
            val guide = bot.world.economy.peekPrice(id)
            val spare = spare(bot, quote.item, reserve[id] ?: 0)
            val asked = askingPrice(bot, item, guide, spare)
            if (asked < 1) return@mapNotNull null
            if (atOnce) {
                val buyers = BotExchangeBook.wanted(bot, item, BotExchangeBook.least(bot, item, guide), spare)
                    ?: return@mapNotNull null
                val quantity = minOf(buyers.quantity, Int.MAX_VALUE / buyers.worst)
                return@mapNotNull Lot(id, quantity, buyers.worst, guide, spare).takeIf { it.worth >= soldNow }
            }
            // The most valuable buyer is one that is there already, so the price goes down to what it pays.
            val price = BotExchangeBook.saleMeeting(bot, item, guide, asked, spare) ?: asked
            val quantity = minOf(spare, Int.MAX_VALUE / price)
            Lot(id, quantity, price, guide, spare).takeIf {
                it.quantity > 0 && (it.worth >= minimum || it.worth >= soldNow &&
                    BotExchangeBook.wanted(bot, item, price.toLong(), quantity)?.quantity == quantity)
            }
        }.sortedByDescending { it.worth }.take(most)
    }

    /**
     * What the bot can offer of [surplus], which leaves out what it retains already. What [BotExchangeKeep] holds back
     * is not held back on top of that: the bot keeps the larger of the two.
     */
    private fun spare(bot: Bot, surplus: Item, keep: Int): Int {
        if (keep <= 0) return surplus.amount
        val note = itemDef(surplus.id).notedId.orElse(-1)
        val owned = bot.itemTracker.count(surplus.id).toLong() + if (note == -1) 0 else bot.itemTracker.count(note)
        return minOf(surplus.amount.toLong(), owned - keep).coerceAtLeast(0L).toInt()
    }

    /**
     * What a bot asks for one of an item: a little off the guide price, see [BotExchangePricing.firstSalePercent], and
     * more while it is wanted, or the price that it remembers, less than a shop asks that sells it, and never less than
     * a shop or high alchemy brings. Gear that does not sell, from a bot that cannot alch it, is asked no more than one
     * that alchs it would pay, see [AlchemyWorth.alcherPrice]. 0 if that is more than any step leads to, so the bot
     * keeps the item off the exchange. What others offer is not looked at here, see [BotExchangeBook] for that.
     */
    fun askingPrice(bot: Bot, itemId: Int, guide: Long = bot.world.economy.peekPrice(itemId), lot: Int = 0): Int {
        if (guide < 1 || AlchemyWorth.alchRather(bot, itemId)) return 0
        val floor = BotExchangePricing.saleFloor(bot, itemId)
        if (floor > BotExchangePricing.highest(guide)) return 0
        val demand = BotExchangePricing.demand(bot, itemId, guide)
        val own = lot.coerceAtLeast(1)
        val shift = BotExchangePricing.shift(bot, itemId, guide, demand, own)
        val price = BotExchangePricing.rememberedPrice(bot, OfferType.SELL, itemId, guide) ?: run {
            val percent = BotExchangePricing.firstSalePercent(bot, itemId,
                bot.inventory.computeNonDynamicAmountForId(995).toLong() +
                    bot.bank.computeNonDynamicAmountForId(995) < BotExchangeBuying.KEPT_COINS)
            val scarce = if (demand.market(own) == BotExchangeRules.Market.WANTED)
                BotExchangeRules.SCARCE_PERCENT else 0.0
            BotExchangePricing.at(guide, percent + scarce + shift)
        }
        // Nobody pays more than a shop asks, so what one sells is asked for a little less.
        val shop = BotExchangePricing.shopAsks(bot, itemId, own)?.let(BotExchangePricing::below) ?: Long.MAX_VALUE
        val asked = maxOf(BotExchangePricing.within(bot, itemId, guide, price), demand.askLimit(guide, own, shift))
        val alcher = AlchemyWorth.alcherPrice(bot, itemId)?.toLong() ?: Long.MAX_VALUE
        return maxOf(minOf(asked, shop, alcher), floor)
            .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
    }

    /** How many offers the bot can still place. */
    fun freeSlots(bot: Bot): Int {
        val used = BotExchangeStock.offers(bot).mapTo(HashSet()) { it.slot }
        return (0 until minOf(SLOTS, Luna.settings().exchange().slots())).count { it !in used }
    }

    /** A visit begins. Until [visited] says that it worked, the bot waits as after one that did not. */
    fun visiting(bot: Bot, now: Long = System.currentTimeMillis()) = wait(bot, now, FAILED_MILLIS)

    /** A visit placed what it came for. */
    fun visited(bot: Bot, now: Long = System.currentTimeMillis()) = wait(bot, now, VISIT_MILLIS)

    private fun wait(bot: Bot, now: Long, millis: Long) {
        bot.nextExchangeVisit = now + millis + Math.floorMod(bot.usernameHash, millis / 2)
    }

    private const val SLOTS = 8
}
