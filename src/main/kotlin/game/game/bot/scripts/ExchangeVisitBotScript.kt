package game.bot.scripts

import api.bot.action.BotExchangeFailure
import api.bot.action.BotExchangeGoods
import api.bot.Suspendable.naturalDelay
import api.bot.action.BotExchangeResult
import api.bot.action.trading.BotExchangeBuying
import api.bot.action.trading.BotExchangeBuying.Bid
import api.bot.action.trading.BotExchangeBuying.Ending
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotExchangeSelling.Lot
import api.bot.script.DynamicBotScript
import api.bot.webwalk.plan.BankAccess
import api.bot.zone.SubZone
import api.predef.*
import api.predef.ext.*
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
 * A short visit to the Grand Exchange: walk there, end the buy offers that are over, collect what is ready, take the
 * goods out of the bank as notes, place the offers to sell and then those to buy, and leave.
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
 * @author cbartram
 */
class ExchangeVisitBotScript(bot: Bot, lots: List<Lot>, duration: Duration = 8.minutes,
                             buys: List<Bid> = emptyList(), endings: List<Ending> = emptyList()) :
    DynamicBotScript(bot) {

    private val pending = ArrayList(lots)
    private val bids = ArrayList(buys)
    private val ending = ArrayList(endings)
    private val planned = lots.size + buys.size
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

    override suspend fun init(resumed: Boolean): Boolean {
        if (started == 0L) {
            started = System.currentTimeMillis()
            BotExchangeSelling.visiting(bot, started)
            bot.log("Grand Exchange: going to sell ${pending.size} lot(s), offer to buy ${bids.size} and end " +
                "${ending.size} offer(s).")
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
            if (pending.isNotEmpty()) cutToSpare()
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
                    placed++
                    bot.log("Grand Exchange: offered ${lot.quantity} x ${name(lot.itemId)} at ${lot.price} coins " +
                        "(guide ${lot.guide}, ${percent(lot)}% for this bot), worth ${lot.worth}. It can spare " +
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
        if (buy()) outcome = DONE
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
            when (val result = handler.exchange.abort(offer.slot)) {
                is BotExchangeResult.Finished -> ending.removeAt(0)
                is BotExchangeResult.Aborted -> {
                    ending.removeAt(0)
                    ended++
                    if (next.givesUp) BotExchangeBuying.giveUp(bot, next.itemId)
                    bot.log("Grand Exchange: ended its offer to buy ${name(next.itemId)}, since ${next.why}.")
                }
                is BotExchangeResult.Failed -> {
                    // The offer of this slot is another one by now, or gone.
                    if (result.reason == BotExchangeFailure.NOTHING_TO_DO) {
                        ending.removeAt(0)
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
        // What was just ended is ready once it is on the disk.
        repeat(COLLECT_TRIES) {
            val waiting = handler.exchange.offers().any { it.readyItems > 0 || it.readyCoins > 0 }
            if (!waiting) return true
            if (handler.exchange.hasReady()) {
                handler.exchange.collect()
                return true
            }
            delay(TICK)
        }
        return true
    }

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
        val shop = bid.shop?.let { "the cheapest shop it can reach asks $it" } ?: "no shop it can reach sells it"
        val making = bid.making?.let { ", and making one costs it $it" } ?: ""
        val percent = BotExchangeSelling.priceOffset(bot, bid.itemId).let { if (it > 0) "+$it" else "$it" }
        bot.log("Grand Exchange: offering to buy ${bid.quantity} x ${name(bid.itemId)} at ${bid.price} coins for " +
            "${bid.want.label} (has ${bid.owned}, wants ${bid.target}). On the exchange, since $shop$making. " +
            "Price: guide ${bid.guide}, $percent% for this bot, and no more than the shop or making it.")
    }

    /** Takes what changed on the way off the lots: less to spare, a full slot or an offer of the same item. */
    private fun cutToSpare() {
        // All that can be spared, and not only as much as there are slots, so that no lot that was taken out is lost.
        val now = BotExchangeSelling.lots(bot, most = Int.MAX_VALUE).associateBy { it.itemId }
        val kept = pending.mapNotNull { lot ->
            val spare = now[lot.itemId] ?: return@mapNotNull null
            lot.copy(quantity = minOf(lot.quantity, spare.quantity))
        }
        pending.clear()
        pending.addAll(kept.take(BotExchangeSelling.freeSlots(bot)))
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

    private fun percent(lot: Lot): String =
        BotExchangeSelling.priceOffset(bot, lot.itemId).let { if (it > 0) "+$it" else "$it" }

    private fun name(itemId: Int): String = itemDef(itemId).name

    private companion object {
        const val DONE = "all done"

        /** How many ticks the visit waits for an ended offer to be ready. */
        const val COLLECT_TRIES = 10
        val TICK = 600.milliseconds
    }
}
