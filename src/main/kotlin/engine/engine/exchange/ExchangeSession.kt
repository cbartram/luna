package engine.exchange

import api.item.charge.ChargedWeapons
import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import io.luna.game.model.EntityState
import io.luna.game.model.mob.Player

/**
 * Why something was not done on the exchange. Nothing changed, and [message] is what the player is told.
 *
 * @author cbartram
 */
enum class ExchangeRefusal(val message: String) {
    SESSION_ENDED("You are no longer using the Grand Exchange."),
    CLOSED("The Grand Exchange takes no new offers at the moment."),
    UNAVAILABLE("The Grand Exchange is not available right now. Please try again in a moment."),
    ACCOUNT("You can't use the Grand Exchange."),
    LOGGING_OUT("You can't use the Grand Exchange while logging out."),
    DEAD("You can't do that right now."),
    TRADING("You can't use the Grand Exchange while trading."),
    DUELING("You can't use the Grand Exchange while dueling."),
    WILDERNESS("You can't use the Grand Exchange in the Wilderness."),
    ELSEWHERE("You can't use the Grand Exchange here."),
    BANK_PIN("You need to enter your Bank PIN first."),
    INCOMPLETE("Choose an item, a quantity and a price first."),
    QUANTITY("The quantity has to be at least 1."),
    PRICE("The price has to be at least 1 coin."),
    TOO_EXPENSIVE("That is more than 2,147,483,647 coins in total."),
    COINS("You can't trade coins on the Grand Exchange."),
    NOT_LISTED("That item can't be traded on the Grand Exchange."),
    HAS_OWN_DATA("You can't trade that item in its current state."),
    CHARGED(ChargedWeapons.UNCHARGE_FIRST),
    NOT_ENOUGH_ITEMS("You don't have that many of that item."),
    NOT_ENOUGH_COINS("You don't have enough coins to make that offer."),
    NO_FREE_SLOT("You don't have a free offer slot."),
    SLOT_UNAVAILABLE("That offer slot is not free."),
    NO_OFFER("There is no offer in that slot."),
    NOT_OPEN("That offer has already ended."),
    NOTHING_TO_COLLECT("There is nothing to collect from that offer."),
    NOTHING_READY("You have nothing to collect."),
    INVENTORY_FULL("You don't have enough space in your inventory."),
    BANK_FULL("You don't have enough space in your bank."),
    FAILED("Something went wrong. Please try again."),
    COLLECT_ONLY("You can only make and abort offers at the Grand Exchange.")
}

/**
 * What the last offer that an account placed was, as "type item quantity price", or empty.
 */
internal var Player.lastOffer by Attr.string().persist("exchange_last_offer")

/** The percentage of the player's own button that lowers a price, or 0 while none is chosen. */
internal var Player.exchangeLowerPercent by Attr.int().persist("exchange_lower_percent")

/** The percentage of the player's own button that raises a price, or 0 while none is chosen. */
internal var Player.exchangeRaisePercent by Attr.int().persist("exchange_raise_percent")

/**
 * The last offer that an account placed, for "Repeat Offer".
 *
 * @author cbartram
 */
data class LastOffer(val type: OfferType, val itemId: Int, val quantity: Int, val price: Int)

/**
 * The last offer that this account placed, or `null` if it has placed none.
 */
fun Player.lastExchangeOffer(): LastOffer? {
    val parts = lastOffer.split(' ')
    if (parts.size != 4) return null
    val type = OfferType.entries.find { it.name == parts[0] } ?: return null
    val (item, quantity, price) = parts.drop(1).map { it.toIntOrNull() ?: return null }
    return LastOffer(type, item, quantity, price)
}

/**
 * What became of something that was asked of an [ExchangeSession].
 *
 * @author cbartram
 */
sealed interface ExchangeResult {

    /** The offer was placed. [offer] is as it is after the trades that it caused at once. */
    data class Placed(val offer: ExchangeOffer) : ExchangeResult

    /** The offer was ended. What it still held can be collected. */
    data class Aborted(val offer: ExchangeOffer) : ExchangeResult

    /** [items] and [coins] were handed over. [left] is the offer, or `null` if its slot is free now. */
    data class Collected(val items: Int, val coins: Long, val left: ExchangeOffer?) : ExchangeResult

    /** Nothing changed. */
    data class Refused(val reason: ExchangeRefusal) : ExchangeResult
}

/**
 * What one player or bot has open on the Grand Exchange, and the only way for them to place, abort and collect. Screens,
 * bots and commands go through it, so every check is in one place. All checks happen again with each request, since
 * items and coins can be gone by then.
 *
 * It ends when it is closed, when its owner moves, logs out or dies, and when another one is opened for the same
 * account. An ended session refuses everything. A refusal is sent to the player as a message.
 *
 * A session of the collection box, [collectOnly], collects and does nothing else, wherever its owner stands.
 *
 * Slots are numbered from 0. All of it belongs to the game thread.
 *
 * @author cbartram
 */
class ExchangeSession internal constructor(private val service: ExchangeService, val player: Player,
                                           val collectOnly: Boolean = false) {

    /** The slot that is being set up or looked at. */
    var slot: Int? = null

    /** If an offer to buy or to sell is being set up. */
    var type: OfferType? = null

    /** The item of the offer being set up. A bank note counts as its item. */
    var itemId: Int? = null

    /** How many to buy or sell. */
    var quantity = 0

    /** The price for each. */
    var price = 0

    /** Why the last request that was refused was refused. Bots read it, as they cannot read the chat. */
    internal var lastRefusal: ExchangeRefusal? = null

    private val position = player.position

    private var ended = false

    /** If requests can still be made. */
    val isOpen: Boolean
        get() = !ended && player.state == EntityState.ACTIVE && player.health > 0 && player.position == position

    /** If a new offer can be placed at all, which the settings decide. */
    val takesOffers: Boolean
        get() = service.isEnabled

    /**
     * Starts setting up an offer, without an item, quantity or price.
     */
    fun setUp(type: OfferType, slot: Int? = null) {
        this.type = type
        this.slot = slot
        itemId = null
        quantity = 0
        price = 0
    }

    /**
     * Ends the session.
     */
    fun close() {
        ended = true
        service.forget(this)
    }

    internal fun ended() {
        ended = true
    }

    /** The offers of the owner, by slot. */
    fun offers(): List<ExchangeOffer> = service.offersOf(player.username).sortedBy { it.slot }

    /** The offer in a slot, or `null` if it is empty. */
    fun offer(slot: Int): ExchangeOffer? = service.offersOf(player.username).find { it.slot == slot }

    /**
     * The sales tax of selling [quantity] of an item at [price], 0 for an exempt or cheap one, or `null` while the tax is
     * off.
     */
    fun saleTax(itemId: Int, price: Int, quantity: Int): Long? = service.saleTax(itemId, price, quantity)

    /**
     * If the last change of an offer is on the disk, so that it can be collected from.
     */
    fun isSaved(offerId: Long): Boolean = service.isSaved(offerId) && !service.isBusy

    /**
     * Places the offer that was set up. A sell offer takes its items or notes from the inventory. A buy offer takes its
     * coins from the inventory, and what is missing there from the bank, and needs the Bank PIN of an account that has
     * one. Afterwards nothing is set up any more, so that
     * a second confirmation places nothing.
     */
    fun confirm(): ExchangeResult {
        if (!isOpen) return refuse(ExchangeRefusal.SESSION_ENDED)
        if (collectOnly) return refuse(ExchangeRefusal.COLLECT_ONLY)
        val type = type
        val item = itemId
        if (type == null || item == null) return refuse(ExchangeRefusal.INCOMPLETE)
        val result = ExchangeTransfers.place(service, player, type, item, quantity, price, slot)
        if (result is ExchangeResult.Placed) {
            val placed = result.offer
            player.lastOffer = "${placed.type.name} ${placed.itemId} ${placed.quantity} ${placed.price}"
            slot = result.offer.slot
            this.type = null
            itemId = null
            quantity = 0
            price = 0
        }
        return told(result)
    }

    /**
     * Ends the open offer in a slot. Nothing moves until it is collected.
     */
    fun abort(slot: Int): ExchangeResult {
        if (!isOpen) return refuse(ExchangeRefusal.SESSION_ENDED)
        if (collectOnly) return refuse(ExchangeRefusal.COLLECT_ONLY)
        return told(ExchangeTransfers.abort(service, player, slot))
    }

    /**
     * Hands over what an offer has ready, or as much of it as fits. The rest stays ready. An account with a Bank PIN
     * has to have entered it.
     *
     * @param toBank Into the bank instead of the inventory.
     * @param asItems Keeps more than one of an item that does not stack as items instead of notes. A bank holds no
     * notes, so it makes no difference there.
     * @param items If the ready items are wanted.
     * @param coins If the ready coins are wanted.
     */
    fun collect(slot: Int, toBank: Boolean = false, asItems: Boolean = false, items: Boolean = true,
                coins: Boolean = true): ExchangeResult {
        if (!isOpen) return refuse(ExchangeRefusal.SESSION_ENDED)
        return told(ExchangeTransfers.collect(service, player, slot, toBank, asItems, items, coins))
    }

    /**
     * Collects what every offer has ready, as [collect] does for one, with items that do not stack as notes in the
     * inventory. What does not fit stays with its offer, and so does the offer whose last change is not on the disk yet.
     * The others are still collected. A refusal that holds for all of them, such as a Bank PIN that has not been
     * entered, ends it there. Each reason is told once.
     *
     * @return What became of each offer that had something ready, in the order of the slots, up to where it ended. With
     * nothing ready, or an ended session, it is one refusal.
     */
    fun collectAll(toBank: Boolean = false): List<ExchangeResult> {
        if (!isOpen) return listOf(refuse(ExchangeRefusal.SESSION_ENDED))
        val ready = offers().filter { it.readyItems > 0 || it.readyCoins > 0 }
        if (ready.isEmpty()) return listOf(refuse(ExchangeRefusal.NOTHING_READY))
        val results = ArrayList<ExchangeResult>()
        val told = HashSet<ExchangeRefusal>()
        for (offer in ready) {
            val result = ExchangeTransfers.collect(service, player, offer.slot, toBank, false, true, true)
            results += result
            val reason = when (result) {
                is ExchangeResult.Refused -> result.reason
                is ExchangeResult.Collected -> result.left
                    ?.takeIf { it.readyItems > 0 || it.readyCoins > 0 }
                    ?.let { if (toBank) ExchangeRefusal.BANK_FULL else ExchangeRefusal.INVENTORY_FULL }

                else -> null
            }
            if (reason != null) lastRefusal = reason
            if (reason != null && told.add(reason)) player.sendMessage(reason.message)
            if (result is ExchangeResult.Refused && result.reason !in OF_ONE_OFFER) break
        }
        return results
    }

    private fun refuse(reason: ExchangeRefusal) = told(ExchangeResult.Refused(reason))

    private fun told(result: ExchangeResult): ExchangeResult {
        if (result is ExchangeResult.Refused) {
            lastRefusal = result.reason
            player.sendMessage(result.reason.message)
        }
        return result
    }

    private companion object {

        /** The refusals that say nothing about the next offer. */
        val OF_ONE_OFFER = setOf(ExchangeRefusal.INVENTORY_FULL, ExchangeRefusal.BANK_FULL,
            ExchangeRefusal.UNAVAILABLE, ExchangeRefusal.NO_OFFER, ExchangeRefusal.NOTHING_TO_COLLECT,
            ExchangeRefusal.FAILED)
    }
}
