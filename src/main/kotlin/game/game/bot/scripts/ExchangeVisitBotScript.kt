package game.bot.scripts

import api.bot.action.BotExchangeFailure
import api.bot.action.BotExchangeGoods
import api.bot.Suspendable.naturalDelay
import api.bot.action.BotExchangeResult
import api.bot.action.trading.BotExchangeBook
import api.bot.action.trading.BotExchangeOrders
import api.bot.action.trading.BotExchangeBuying
import api.bot.action.trading.BotExchangeBuying.Bid
import api.bot.action.trading.BotExchangeBuying.Ending
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotExchangePricing
import api.bot.action.trading.BotExchangeSelling.Lot
import api.bot.script.DynamicBotScript
import api.bot.webwalk.plan.BankAccess
import api.bot.zone.SubZone
import api.predef.*
import api.predef.ext.*
import engine.exchange.ExchangeOffer
import engine.exchange.OfferType
import io.luna.game.model.item.Item
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.varp.PersistentVarp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * A short visit to the Grand Exchange: walk there, end the offers that are over or move to another price, collect what
 * is ready, take the goods out of the bank as notes, place the offers to sell and then those to buy, collect what has
 * traded at once, and leave. An offer that takes the place of another is placed only once that one has ended and what it
 * held is collected.
 *
 * What it buys is checked again at the desks: a want can be met, or the coins spent, on the way there.
 *
 * The lots are chosen before the bot sets off, and are cut to what it can still spare when it arrives. A script that is
 * paused runs again from its start, so the lots that are left stay here, and the order that was asked last is asked
 * again with the same four values. It is not saved: after a logout the offers that were placed are still there, and a
 * later visit offers none of their items again.
 *
 * Goods that were taken out and not offered go back into the bank. What was taken out is remembered with the bot, see
 * [BotExchangeGoods], for a visit that does not get as far as that.
 *
 * With [stock] the lots are offered as they are, see [api.bot.action.trading.BotArmourStock].
 *
 * A visit for a [BotExchangeOrders.Sale] offers no more than those goods, at a price that the offers to buy them pay now.
 *
 * @author cbartram
 */
class ExchangeVisitBotScript(bot: Bot, lots: List<Lot>, duration: Duration = 8.minutes,
                             buys: List<Bid> = emptyList(), endings: List<Ending> = emptyList(),
                             private val atOnce: Boolean = false,
                             private val order: BotExchangeOrders.Sale? = null,
                             private val stock: Boolean = false) :
    DynamicBotScript(bot) {

    /** What takes the place of an offer is only placed once that one has ended. */
    private val pending = ArrayList(lots.filter { lot -> endings.none { it.sale?.itemId == lot.itemId } })
    private val bids = ArrayList(buys.filter { bid -> endings.none { it.bid?.itemId == bid.itemId } })
    private val ending = ArrayList(endings)
    private var planned = pending.size + bids.size
    /** If the first bid has been asked for. It is then asked again with the same values. */
    private var asked = false
    private var ended = 0
    private val deadline = System.currentTimeMillis() + duration.inWholeMilliseconds
    private var started = 0L
    private var fetched = false
    private var over = false
    private var refused: String? = null
    /** How many offers the visit has placed so far. */
    var placed = 0
        private set
    private var cutOff = 0
    private var previousBankMode: Int? = null

    /** Why the visit ended, for the log. */
    private var outcome = "it took too long"

    /** The item that the visit offers for sale first, or -1 if it sells nothing. */
    val firstSale: Int = lots.firstOrNull()?.itemId ?: -1

    /** If the visit is going to offer an item for sale, for at least [least] coins each. */
    fun sells(itemId: Int, least: Long = 0L): Boolean =
        (pending + ending.mapNotNull { it.sale }).any { it.itemId == itemId && it.price >= least }

    /** If the visit is going to offer to buy an item. */
    fun buys(itemId: Int): Boolean = (bids + ending.mapNotNull { it.bid }).any { it.itemId == itemId }

    override suspend fun init(resumed: Boolean): Boolean {
        if (started == 0L) {
            started = System.currentTimeMillis()
            BotExchangeSelling.visiting(bot, started)
            bot.log("Grand Exchange: going to sell ${pending.size} lot(s), offer to buy ${bids.size} and end " +
                "${ending.size} offer(s), of which ${ending.count { it.next != null }} move to another price.")
        }
        return false
    }

    override suspend fun run(): Boolean {
        // A script that is paused while it puts goods back does not begin the visit again.
        if (!over) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining > 0) withTimeoutOrNull(remaining) { visit() }
            over = true
        }
        // When no bank is reached the goods stay with the bot, which goes to one before it does anything else.
        if (withTimeoutOrNull(2.minutes) { BotExchangeGoods.putBack(bot, handler) } != true) {
            bot.log("Grand Exchange: the goods that were not offered are still in the inventory.")
        }
        refused?.let { outcome = it }
        if (outcome == DONE && (placed > 0 || ended > 0)) BotExchangeSelling.visited(bot)
        val took = (System.currentTimeMillis() - started) / 1_000
        bot.log("Grand Exchange: visit over after ${took}s, placed $placed of $planned offer(s): $outcome.")
        return true
    }

    private suspend fun visit() {
        if (!fetched) {
            if (!handler.webWalkTo(SubZone.GRAND_EXCHANGE, radius = 3, bank = BankAccess.NONE)) {
                outcome = "no path to the desks"
                return
            }
            if (!endAndCollect()) return
            // Stock that was bought to be offered is not weighed against what the bot keeps for itself.
            if (!stock && (pending.isNotEmpty() || bids.isNotEmpty() && BotExchangeOrders.held(bot) > 0)) cutToSpare()
            if (pending.isEmpty() && bids.isEmpty()) {
                outcome = if (ended > 0) DONE else "nothing is left to spare"
                return
            }
            if (pending.isNotEmpty() && !fetch()) {
                outcome = "the goods did not come out of the bank"
                return
            }
            fetched = true
        }
        while (pending.isNotEmpty()) {
            val lot = pending.first()
            when (val result = handler.exchange.sell(lot.itemId, lot.quantity, lot.price)) {
                is BotExchangeResult.Placed -> {
                    pending.removeAt(0)
                    // What a step led to has served once the offer is there.
                    BotExchangePricing.forget(bot, OfferType.SELL, lot.itemId)
                    placed++
                    order?.let { sale ->
                        val filled = handler.exchange.offers().find { it.id == result.offer.id }?.filled
                        sale.done = true
                        sale.offered(lot.quantity, lot.price, filled ?: result.offer.filled)
                    }
                    bot.log("Grand Exchange: offered ${lot.quantity} x ${name(lot.itemId)} at ${lot.price} coins " +
                        "(guide ${lot.guide}, ${percent(lot.price, lot.guide)}% off it), worth ${lot.worth}. It can spare " +
                        "${lot.spare}, and its most valuable lots come first.")
                }
                is BotExchangeResult.Failed -> when (result.reason) {
                    // The same order is asked again, and finds its offer if it was placed.
                    BotExchangeFailure.INTERRUPTED -> {
                        if (++cutOff > 2) {
                            outcome = "it was cut off"
                            return
                        }
                        delay(3.seconds)
                    }
                    BotExchangeFailure.REFUSED -> {
                        pending.removeAt(0)
                        BotExchangePricing.forget(bot, OfferType.SELL, lot.itemId)
                        refused = "${name(lot.itemId)} was refused, ${result.refusal}"
                        bot.log("Grand Exchange: did not offer ${name(lot.itemId)}: ${result.refusal}.")
                    }
                    else -> {
                        outcome = result.reason.name
                        return
                    }
                }
                else -> {
                    outcome = "no offer came of it"
                    return
                }
            }
        }
        if (!buy()) return
        outcome = DONE
        // Whoever wanted the other side of an offer was there already, so its coins or goods come along.
        collect()
    }

    /**
     * Ends the offers that are over, and collects what any offer has ready, which frees its slot.
     *
     * @return If the visit goes on.
     */
    private suspend fun endAndCollect(): Boolean {
        while (ending.isNotEmpty()) {
            val next = ending.first()
            val offer = handler.exchange.offers().find { it.id == next.offerId }
            if (offer == null) {
                ending.removeAt(0)
                continue
            }
            // Kept before the offer ends, so that a later visit goes on from it when this one is cut off.
            next.next?.let { BotExchangePricing.remember(bot, next.type, next.itemId, it, guideOf(next)) }
            when (val result = handler.exchange.abort(offer.slot)) {
                is BotExchangeResult.Finished -> {
                    ending.removeAt(0)
                    // It sold or bought all of it, so the next offer starts at a first price again.
                    BotExchangePricing.forget(bot, next.type, next.itemId)
                }
                is BotExchangeResult.Aborted -> {
                    ending.removeAt(0)
                    ended++
                    followUp(next, offer)
                }
                is BotExchangeResult.Failed -> {
                    // The offer of this slot is another one by now, or gone.
                    if (result.reason == BotExchangeFailure.NOTHING_TO_DO) {
                        ending.removeAt(0)
                        if (handler.exchange.offers().any { it.id == next.offerId && it.remaining == 0 }) {
                            BotExchangePricing.forget(bot, next.type, next.itemId)
                        }
                        continue
                    }
                    if (result.reason != BotExchangeFailure.INTERRUPTED || ++cutOff > 2) {
                        outcome = result.reason.name
                        return false
                    }
                    delay(3.seconds)
                }
                else -> ending.removeAt(0)
            }
        }
        collect()
        return true
    }

    /** Takes what the offers have ready to the bank, as soon as what has just happened is on the disk. */
    private suspend fun collect() {
        repeat(COLLECT_TRIES) {
            if (handler.exchange.offers().none { it.readyItems > 0 || it.readyCoins > 0 }) return
            if (handler.exchange.hasReady()) {
                handler.exchange.collect()
                return
            }
            delay(TICK)
        }
    }

    /** What follows from an offer that was ended: the offer that takes its place, or that the item is left alone. */
    private fun followUp(ending: Ending, offer: ExchangeOffer) {
        val side = if (ending.type == OfferType.BUY) "to buy" else "to sell"
        if (ending.next != null) {
            ending.sale?.let { pending.add(0, it) }
            ending.bid?.let {
                bids.add(0, it)
                asked = false
            }
            planned++
            bot.log("Grand Exchange: moves its offer $side ${name(ending.itemId)} from ${offer.price} to " +
                "${ending.next} coins, since ${ending.why}.")
            return
        }
        if (ending.givesUp) {
            if (ending.type == OfferType.BUY) BotExchangeBuying.giveUp(bot, ending.itemId)
            else BotExchangeBuying.keepOff(bot, ending.itemId)
            BotExchangePricing.forget(bot, ending.type, ending.itemId)
        }
        bot.log("Grand Exchange: ended its offer $side ${name(ending.itemId)}, since ${ending.why}. It was at " +
            "${offer.price} coins.")
    }

    private fun guideOf(ending: Ending): Long = ending.sale?.guide ?: ending.bid?.guide ?: 0L

    /**
     * Places the offers to buy, one after the other.
     *
     * @return If it got to the end of them. Otherwise [outcome] says why not.
     */
    private suspend fun buy(): Boolean {
        while (bids.isNotEmpty()) {
            if (!asked) {
                val still = BotExchangeBuying.stillWanted(bot, bids.first())
                if (still == null) {
                    bot.log("Grand Exchange: does not offer for ${name(bids.first().itemId)} any more.")
                    BotExchangePricing.forget(bot, OfferType.BUY, bids.first().itemId)
                    bids.removeAt(0)
                    continue
                }
                bids[0] = still
                BotExchangeBuying.remember(bot, still)
                asked = true
            }
            val bid = bids.first()
            when (val result = handler.exchange.buy(bid.itemId, bid.quantity, bid.price)) {
                is BotExchangeResult.Placed -> {
                    bids.removeAt(0)
                    BotExchangePricing.forget(bot, OfferType.BUY, bid.itemId)
                    asked = false
                    placed++
                    log(bid)
                }
                is BotExchangeResult.Failed -> when (result.reason) {
                    BotExchangeFailure.INTERRUPTED -> {
                        if (++cutOff > 2) {
                            outcome = "it was cut off"
                            return false
                        }
                        delay(3.seconds)
                    }
                    BotExchangeFailure.REFUSED -> {
                        BotExchangeBuying.forget(bot, bid)
                        BotExchangePricing.forget(bot, OfferType.BUY, bid.itemId)
                        bids.removeAt(0)
                        asked = false
                        refused = "${name(bid.itemId)} was refused, ${result.refusal}"
                        bot.log("Grand Exchange: did not offer for ${name(bid.itemId)}: ${result.refusal}.")
                    }
                    else -> {
                        outcome = result.reason.name
                        return false
                    }
                }
                else -> {
                    outcome = "no offer came of it"
                    return false
                }
            }
        }
        return true
    }

    private fun log(bid: Bid) {
        if (bid.want == BotExchangeBuying.Want.STOCK) {
            bot.log("Grand Exchange: offering to buy ${bid.quantity} x ${name(bid.itemId)} at ${bid.price} coins " +
                "for ${bid.want.label}. It has got ${bot.memory?.market?.salePrice(bid.itemId)} coins each for it " +
                "by hand and has ${bid.owned}. Price: guide ${bid.guide}, ${percent(bid.price, bid.guide)}% off it.")
            return
        }
        val shop = bid.shop?.let { "the cheapest shop it can reach asks $it" } ?: "no shop it can reach sells it"
        val making = bid.making?.let { ", and making one costs it $it" } ?: ""

        bot.log("Grand Exchange: offering to buy ${bid.quantity} x ${name(bid.itemId)} at ${bid.price} coins for " +
            "${bid.want.label} (has ${bid.owned}, wants ${bid.target}). On the exchange, since $shop$making. " +
            "Price: guide ${bid.guide}, ${percent(bid.price, bid.guide)}% off it for this bot, and no more than " +
            "the shop or making it.")
    }

    /** Takes what changed on the way off the lots: less to spare, a full slot or an offer of the same item. */
    private fun cutToSpare() {
        if (order != null) {
            cutToOrder(order)
            return
        }
        // All that can be spared, and not only as much as there are slots, so that no lot that was taken out is lost.
        val now = BotExchangeSelling.lots(bot, most = Int.MAX_VALUE, atOnce = atOnce).associateBy { it.itemId }
        val kept = pending.mapNotNull { lot ->
            val spare = now[lot.itemId]
            if (spare == null) {
                bot.log("Grand Exchange: keeps ${name(lot.itemId)}, which it does not offer any more.")
                BotExchangePricing.forget(bot, OfferType.SELL, lot.itemId)
            }
            spare ?: return@mapNotNull null
            // For what has to sell at once, those who buy it now say how many and for how much.
            if (atOnce) spare else lot.copy(quantity = minOf(lot.quantity, spare.quantity))
        }
        // A slot stays for each item that the bot works for.
        val held = BotExchangeOrders.held(bot)
        val room = (BotExchangeSelling.freeSlots(bot) - held).coerceAtLeast(0)
        pending.clear()
        pending.addAll(kept.take(room))
        while (held > 0 && bids.size > room - pending.size) bids.removeAt(bids.lastIndex)
    }

    /** Cuts the lot of a sale for buy offers to what is still spare of it and to what the offers take now. */
    private fun cutToOrder(sale: BotExchangeOrders.Sale) {
        sale.looked = true
        val lot = pending.first()
        val spare = BotExchangeOrders.spare(bot, sale.itemId, sale.amount, sale.retained, sale.boughtForIt)
        val buyers = if (spare > 0 && BotExchangeOrders.canSell(bot, sale.itemId))
            BotExchangeBook.wanted(bot, sale.itemId, sale.least, spare) else null
        pending.clear()
        if (buyers != null) {
            val quantity = minOf(buyers.quantity, Int.MAX_VALUE / buyers.worst)
            pending.add(lot.copy(quantity = quantity, price = buyers.worst, spare = spare))
        }
    }

    /**
     * Takes all lots out in one go. A lot that does not stack and has no note is cut to the room that there is, and the
     * exchange handler takes out nothing more for these lots.
     */
    private suspend fun fetch(): Boolean {
        if (!handler.banking.travelToBankOpen() || !bot.bank.isOpen) return false
        try {
            if (bot.inventory.computeRemainingSize() < pending.size && !handler.banking.depositInventory()) return false
            if (previousBankMode == null) previousBankMode = bot.varpManager.getValue(PersistentVarp.WITHDRAW_AS_NOTE)
            val iterator = pending.listIterator()
            while (iterator.hasNext()) {
                val lot = iterator.next()
                val definition = itemDef(lot.itemId)
                val note = definition.notedId.orElse(lot.itemId)
                var missing = lot.quantity - bot.inventory.computeAmountForId(note) -
                    if (note == lot.itemId) 0 else bot.inventory.computeAmountForId(lot.itemId)
                if (missing <= 0) {
                    BotExchangeGoods.add(bot, lot.itemId)
                    continue
                }
                val free = bot.inventory.computeRemainingSize()
                val room = when {
                    !itemDef(note).isStackable -> free
                    bot.inventory.contains(note) || free > 0 -> Int.MAX_VALUE
                    else -> 0
                }
                if (room < missing) {
                    val quantity = lot.quantity - missing + room
                    if (quantity < 1) {
                        iterator.remove()
                        continue
                    }
                    iterator.set(lot.copy(quantity = quantity))
                    missing = room
                }
                if (missing > 0) {
                    BotExchangeGoods.add(bot, lot.itemId)
                    handler.banking.clickBankingMode(note != lot.itemId)
                    handler.banking.withdraw(Item(lot.itemId, missing))
                }
            }
        } finally {
            bot.overlays.closeWindows()
        }
        bot.naturalDelay()
        return pending.isNotEmpty()
    }

    override suspend fun finish() {
        if (started > 0L) bot.overlays.closeWindows()
        previousBankMode?.let { bot.varpManager.setValue(PersistentVarp.WITHDRAW_AS_NOTE, it) }
        previousBankMode = null
    }

    private fun percent(price: Int, guide: Long): String {
        val percent = if (guide < 1) 0L else Math.round((price - guide) * 100.0 / guide)
        return if (percent > 0) "+$percent" else "$percent"
    }

    private fun name(itemId: Int): String = itemDef(itemId).name

    private companion object {
        const val DONE = "all done"

        /** How many ticks the visit waits for what an offer has ready. */
        const val COLLECT_TRIES = 10
        val TICK = 600.milliseconds
    }
}
