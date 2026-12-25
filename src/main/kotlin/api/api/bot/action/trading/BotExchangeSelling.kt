package api.bot.action.trading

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
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Item
import api.predef.*
import io.luna.game.model.mob.bot.Bot
import java.lang.ref.WeakReference
import kotlin.math.roundToLong

/**
 * Decides when a bot sells on the Grand Exchange, what it offers there and for how much.
 *
 * A bot goes when one of its selling visits falls to the exchange, see [plan]. Selling visits are rare for many bots, so
 * between two activities a bot also looks now and then if it has something to bring there, see [errand].
 *
 * What a bot can spare is what [BotTradeManager.computeOfferItems] says, less what [BotExchangeKeep] holds back.
 * Merchants keep their stock for their own trading. There is at most one open sale of an item, so what a bot gathers while one is open waits for its end.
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

    /** The least time between the starts of two visits of one world, so that bots do not all set off together. */
    private const val START_GAP_MILLIS = 1_000L

    /** How long a bot waits after a visit, and after one that did not work out, both plus up to half of it. */
    private const val VISIT_MILLIS = 20 * 60_000L
    private const val FAILED_MILLIS = 30 * 60_000L

    /** How long a bot with nothing to offer is not looked at again. */
    private const val EMPTY_MILLIS = 5 * 60_000L

    /** How long before its logout a bot begins no errand. */
    private const val LOGOUT_MARGIN_MILLIS = 10 * 60_000L

    /** How far the price of a bot can be from the guide price, in percent. */
    private const val PRICE_SPREAD = 5

    /** Over how long the first errands of bots are spread, counted from when each bot is first free for one. */
    private const val ERRAND_SPREAD_MILLIS = 5 * 60_000L

    private var Bot.nextExchangeVisit by Attr.long()
    private var Bot.nextExchangeErrand by Attr.long()

    /** The world of [nextStart], the earliest time at which its next visit can start. */
    private var startWorld = WeakReference<World>(null)
    private var nextStart = 0L

    /**
     * The lots of a selling visit to the exchange that starts now, or an empty list if this selling visit goes to a
     * market or a shop.
     *
     * @param share The part of the selling visits that goes to the exchange.
     * @param roll A number from 0 up to 1 that decides about this visit.
     */
    fun plan(bot: Bot, now: Long = System.currentTimeMillis(),
             share: () -> Double = { Luna.settings().exchange().botShare() },
             roll: () -> Double = Math::random): List<Lot> {
        val part = partFor(bot, share)
        // Also no visit for a share that is no number.
        if (!(part > 0.0)) return emptyList()
        if (now < bot.nextExchangeVisit) {
            bot.log("Grand Exchange: selling by hand, the next visit is not due for " +
                "${(bot.nextExchangeVisit - now) / 1_000}s.")
            return emptyList()
        }
        if (roll() >= part) {
            bot.log("Grand Exchange: selling by hand this time.")
            return emptyList()
        }
        if (now < startAfter(bot)) {
            bot.log("Grand Exchange: selling by hand, another bot has just set off for the desks.")
            return emptyList()
        }
        return choose(bot, now)
    }

    /**
     * The lots of a visit that a bot makes by itself before it picks its next activity, or an empty list. It looks about
     * twice an hour, and goes with the chance of [share].
     */
    fun errand(bot: Bot, now: Long = System.currentTimeMillis(),
               share: () -> Double = { Luna.settings().exchange().botShare() },
               roll: () -> Double = Math::random): List<Lot> {
        val part = partFor(bot, share)
        if (!(part > 0.0)) return emptyList()
        if (bot.nextExchangeErrand == 0L) {
            bot.nextExchangeErrand = now + Math.floorMod(bot.usernameHash, ERRAND_SPREAD_MILLIS)
        }
        if (now < bot.nextExchangeErrand || now < bot.nextExchangeVisit || leavingSoon(bot, now)) return emptyList()
        // Nothing is decided while another bot has just set off: it asks again before its next activity.
        if (now < startAfter(bot)) return emptyList()
        if (roll() >= part) {
            bot.log("Grand Exchange: no errand to the desks this time.")
            bot.nextExchangeErrand = now + VISIT_MILLIS
            return emptyList()
        }
        val lots = choose(bot, now)
        bot.nextExchangeErrand = now + if (lots.isEmpty()) EMPTY_MILLIS else VISIT_MILLIS
        return lots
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

    private fun leavingSoon(bot: Bot, now: Long): Boolean {
        val logout = bot.world.botManager?.scheduleService?.getLogoutRequest(bot.usernameHash) ?: return false
        return logout.toEpochMilli() - now < LOGOUT_MARGIN_MILLIS
    }

    /** The share that counts for this bot, which is 0 if it does not sell on the exchange now. */
    private fun partFor(bot: Bot, share: () -> Double): Double {
        if (!BotExchangeStock.usable(bot) || bot.preferences.isMerchant || bot.bankPin.isNotEmpty() ||
            bot.state != EntityState.ACTIVE || bot.inWilderness()) return 0.0
        return share()
    }

    /** The lots for a bot that wants to go now. */
    private fun choose(bot: Bot, now: Long): List<Lot> {
        // A sale that was cut off is settled first. Its item is left out, also if its offer has finished since.
        val answered = BotExchangeActionHandler(bot, bot.actionHandler).settleSavedSale()
        val lots = lots(bot, except = setOfNotNull(answered?.itemId))
        if (lots.isEmpty()) {
            bot.log("Grand Exchange: not going, " + if (freeSlots(bot) < 1) "all offer slots are in use." else
                "nothing to spare that it takes and that is worth ${Luna.settings().exchange().botMinOffer()} coins.")
            wait(bot, now, EMPTY_MILLIS)
        }
        return lots
    }

    /** The lots that the bot can offer now, the most valuable first, at most [most] and none of the items [except]. */
    fun lots(bot: Bot, minimum: Int = Luna.settings().exchange().botMinOffer(), most: Int = freeSlots(bot),
             except: Set<Int> = emptySet()): List<Lot> {
        val offers = BotExchangeStock.offers(bot)
        if (most < 1) return emptyList()
        val listed = offers.filter { it.type == OfferType.SELL && it.state == OfferState.OPEN }
            .mapTo(HashSet()) { it.itemId }
        listed += except
        val reserve = BotExchangeKeep.reserve(bot)
        return BotTradeManager.computeOfferItems(bot, BotTradePrice.EXACT, BotTradePurpose.SELL).mapNotNull { quote ->
            val id = quote.item.id
            if (id in listed || !ItemExchangeDefinition.canTrade(id) || bot.incomingAmount(id) > 0) {
                return@mapNotNull null
            }
            val guide = bot.world.economy.peekPrice(id)
            val price = askingPrice(bot, id, guide)
            if (price < 1) return@mapNotNull null
            val spare = spare(bot, quote.item, reserve[id] ?: 0)
            val quantity = minOf(spare, Int.MAX_VALUE / price)
            Lot(id, quantity, price, guide, spare).takeIf { it.quantity > 0 && it.worth >= minimum }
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
     * What a bot asks for one of an item: the guide price, up to [PRICE_SPREAD] percent off, which is always the same for
     * one bot and item. Nothing of the order book is read.
     */
    fun askingPrice(bot: Bot, itemId: Int, guide: Long = bot.world.economy.peekPrice(itemId)): Int {
        if (guide < 1) return 0
        val percent = priceOffset(bot, itemId)
        return (guide * (100 + percent) / 100.0).roundToLong().coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
    }

    /** How many percent the price of this bot for an item is off the guide price. */
    fun priceOffset(bot: Bot, itemId: Int): Int {
        // Names are spread over all the offsets, also for items with numbers next to each other.
        val mixed = (bot.usernameHash.hashCode() * 31 + itemId) * -0x61c88647
        return Math.floorMod(mixed ushr 16, 2 * PRICE_SPREAD + 1) - PRICE_SPREAD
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
