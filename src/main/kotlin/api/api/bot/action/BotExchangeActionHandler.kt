package api.bot.action

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.Suspendable.naturalDelay
import api.bot.Suspendable.naturalMicroDelay
import api.bot.Suspendable.waitFor
import api.bot.action.trading.BotExchangeKeep
import api.bot.action.trading.BotExchangeMerchant
import api.bot.action.trading.BotExchangePricing
import api.bot.script.BotScript.ActionSafety
import engine.controllers.Controllers.inWilderness
import api.bot.webwalk.plan.BankAccess
import api.bot.zone.SubZone
import api.predef.*
import api.predef.ext.*
import api.widget.OptionButton
import engine.bank.Banking
import engine.exchange.CollectionBoxInterface
import engine.exchange.ExchangeDesk
import engine.exchange.ExchangeOffer
import engine.exchange.ExchangeOffersInterface
import engine.exchange.ExchangeRefusal
import engine.exchange.ExchangeSession
import engine.exchange.OfferState
import engine.exchange.OfferType
import game.content.revenantCaves.AncientArtefact
import game.content.bankPin.bankPin
import io.luna.game.model.Position
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.Entity
import io.luna.game.model.EntityState
import io.luna.util.parser.impl.ImportedNpcs
import io.luna.util.parser.impl.ImportedWidgets
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Why a step of a bot on the Grand Exchange did not happen.
 *
 * @author cbartram
 */
enum class BotExchangeFailure {
    /** The exchange is closed, or this bot may not use it. */
    CLOSED,

    /** The account has a Bank PIN, which bots do not enter. */
    BANK_PIN,

    /** No way led to a clerk, or no clerk could be opened. */
    NO_PATH,

    /** All offer slots are in use. */
    NO_FREE_SLOT,

    /** There was nothing to abort or to collect. */
    NOTHING_TO_DO,

    /** The exchange, or a check before asking it, refused. The refusal says why. */
    REFUSED,

    /** The exchange was not available, also after trying again. Try later. */
    UNAVAILABLE,

    /** An attack, a logout, a step or something else ended it first. */
    INTERRUPTED
}

/**
 * What became of one step of a bot on the Grand Exchange.
 *
 * @author cbartram
 */
sealed interface BotExchangeResult {

    /** The offer slots are open at a clerk. */
    object Opened : BotExchangeResult

    /** The offer was placed, as it was after the trades that it caused at once. */
    data class Placed(val offer: ExchangeOffer) : BotExchangeResult

    /** The offer was ended. What it held waits to be collected. */
    data class Aborted(val offer: ExchangeOffer) : BotExchangeResult

    /** The offer had traded all of it before it could be ended, and waits to be collected. */
    data class Finished(val offer: ExchangeOffer) : BotExchangeResult

    /** What came into the inventory and the bank, by item id. Coins are the item 995. */
    data class Collected(val items: Map<Int, Long>) : BotExchangeResult

    data class Failed(val reason: BotExchangeFailure, val refusal: ExchangeRefusal? = null) : BotExchangeResult
}

/**
 * The moves of [bot] on the Grand Exchange. Everything is asked with the clicks of a client, at a clerk or at the
 * collection box of a bank. Only the own offers of the bot are read from the exchange.
 *
 * Every step opens what it needs and closes it again, so nothing stays half set up. What was set up and not confirmed
 * has moved no item and no coin.
 *
 * A script can be paused or lost with its bot's session after "Confirm" and before it has the answer, and then starts
 * over. So [buy] and [sell] save the order with the bot before "Confirm": kind, item, quantity, price, the time and the
 * offers that the bot had, finished ones included. They forget it when they answer, and it ends by itself an hour after
 * it was saved, since an exception or a dropped script gets no answer. An offer is taken for the saved order's own, and
 * answered as [BotExchangeResult.Placed], only if the order asked for is the saved one, the hour is not over and the
 * offer is not among those from before.
 *
 * What this asks of a caller: a bot that was cut off asks for that order again first, with the same four values, before
 * it places another one. So a price that was chosen has to be kept with the job, and not be worked out again. A job
 * that waits longer than an hour is a new order.
 *
 * The exchange has nothing to do with what a bot needs at once: its activities still buy that themselves, also when it
 * is on its way here.
 *
 * * **A logout or a restart of the server** between "Confirm" and the answer: the saved order and the offer are still
 *   there, so asking again within the hour finds the offer, also when it has finished and been collected since.
 * * **A crash** that undoes the offer and not the saved order: nothing is found and the offer is placed. The other way
 *   round cannot happen, as the exchange saves the bot with the offer in one write. A crash right after the answer can
 *   bring the forgotten order back. The next order of the same four values is then answered with that offer.
 * * **An order that was never placed** is placed when it is asked again. One that was placed and never answered is
 *   answered then, or placed once more when the hour is over.
 * * **A different order** after an interruption is placed, and replaces the saved one. The offer of the first stays. If
 *   the first is asked for again after that, it is one more.
 * * **A save without the attribute** has no saved order, and every order is new.
 * * **An offer that was aborted before anything traded**, and then collected, is in no list any more, so its order is
 *   placed anew.
 *
 * An order that was not interrupted never finds an older offer, however equal, and places its own.
 *
 * @author cbartram
 */
class BotExchangeActionHandler(private val bot: Bot, private val handler: BotActionHandler) {

    /** The offers of the bot. */
    fun offers(): List<ExchangeOffer> = BotExchangeStock.offers(bot)

    /**
     * Walks to the desks and opens the offer slots at a clerk. The screen closes with the next step of the bot.
     */
    suspend fun open(): BotExchangeResult {
        blocked()?.let { return it }
        if (screen() != null) return BotExchangeResult.Opened
        if (clerks().isEmpty() &&
            !handler.webWalkTo(SubZone.GRAND_EXCHANGE, radius = ARRIVAL_RADIUS, bank = BankAccess.NONE)) {
            return failed(if (safe()) BotExchangeFailure.NO_PATH else BotExchangeFailure.INTERRUPTED)
        }
        repeat(OPEN_ATTEMPTS) {
            if (!safe()) return failed(BotExchangeFailure.INTERRUPTED)
            val (clerk, stand) = chooseStand() ?: return failed(BotExchangeFailure.NO_PATH)
            if (bot.position != stand && !handler.webWalkTo(stand, bank = BankAccess.NONE)) return@repeat
            // The session ends with a step, so the bot stands still before it asks for one.
            waitFor(5.seconds) { bot.walking.isEmpty }
            delay(TICK)
            if (handler.interactions.interact(CLERK_EXCHANGE, clerk, Banking.BANKER_POLICY, ::safe) &&
                waitFor(5.seconds) { screen() != null }) return BotExchangeResult.Opened
        }
        return failed(if (safe()) BotExchangeFailure.NO_PATH else BotExchangeFailure.INTERRUPTED)
    }

    /**
     * Places an offer to buy. The coins come from the inventory and the bank.
     */
    suspend fun buy(itemId: Int, quantity: Int, price: Int): BotExchangeResult {
        val item = unnoted(itemId)
        placedBefore(OfferType.BUY, item, quantity, price)?.let { return it }
        refusalOf(item, quantity, price)?.let { return it }
        val coins = bot.inventory.computeAmountForId(COINS).toLong() + bot.bank.computeAmountForId(COINS)
        if (coins < quantity.toLong() * price) return refused(ExchangeRefusal.NOT_ENOUGH_COINS)
        return place(OfferType.BUY, item, quantity, price)
    }

    /**
     * Places an offer to sell. What the inventory lacks is withdrawn from a bank first, as notes where there are any.
     */
    suspend fun sell(itemId: Int, quantity: Int, price: Int): BotExchangeResult {
        val item = unnoted(itemId)
        placedBefore(OfferType.SELL, item, quantity, price)?.let { return it }
        refusalOf(item, quantity, price)?.let { return it }
        if (carried(item) + bot.bank.computeAmountForId(item) < quantity) {
            return refused(ExchangeRefusal.NOT_ENOUGH_ITEMS)
        }
        if (carried(item) < quantity) {
            fetch(item, quantity)?.let { return it }
        }
        return place(OfferType.SELL, item, quantity, price)
    }

    /** The offer of the saved order, if that is this order and it was placed, see the class. */
    private fun placedBefore(type: OfferType, item: Int, quantity: Int, price: Int): BotExchangeResult? {
        if (!BotExchangeStock.usable(bot)) return null
        val saved = bot.exchangeOrder.split(' ')
        if (saved.size != 6 || saved.take(4) != orderOf(type, item, quantity, price)) return null
        val time = saved[4].toLongOrNull() ?: return null
        if (now() - time >= ORDER_MILLIS) return null
        val before = saved[5].split(',').mapNotNullTo(HashSet()) { it.toLongOrNull() }
        val offer = everyOffer().firstOrNull {
            it.id !in before && it.type == type && it.itemId == item && it.quantity == quantity && it.price == price
        } ?: return null
        bot.exchangeOrder = ""
        return BotExchangeResult.Placed(offer)
    }

    /**
     * The offer of an order that was cut off before its answer, if it was placed. The saved order is forgotten either
     * way, so that it cannot answer a later order with an old offer.
     */
    internal fun settleSavedOrder(): ExchangeOffer? {
        val saved = bot.exchangeOrder.split(' ')
        if (saved.size != 6) return null
        val type = OfferType.entries.find { it.name == saved[0] } ?: return null
        val (item, quantity, price) = saved.subList(1, 4).map { it.toIntOrNull() ?: return null }
        val answer = placedBefore(type, item, quantity, price) as? BotExchangeResult.Placed
        bot.exchangeOrder = ""
        return answer?.offer
    }

    /** The offers in the slots of the bot, and the finished ones that the exchange still remembers. */
    private fun everyOffer(): List<ExchangeOffer> =
        offers() + bot.world.exchange?.unsavedHistory(bot.username).orEmpty().map { it.offer }

    private fun now(): Long = bot.world.exchange?.now() ?: System.currentTimeMillis()

    private fun orderOf(type: OfferType, item: Int, quantity: Int, price: Int): List<String> =
        listOf(type.name, item.toString(), quantity.toString(), price.toString())

    /**
     * Ends the open offer in a slot, counted from 0. Nothing moves until it is collected. An offer that is aborted
     * already answers [BotExchangeResult.Aborted], and one that has traded all of it [BotExchangeResult.Finished].
     */
    suspend fun abort(slot: Int): BotExchangeResult {
        if (!BotExchangeStock.usable(bot)) return failed(BotExchangeFailure.CLOSED)
        val offer = offers().find { it.slot == slot } ?: return failed(BotExchangeFailure.NOTHING_TO_DO)
        fun ended() = offers().find { it.id == offer.id }?.let {
            when (it.state) {
                OfferState.OPEN -> null
                OfferState.ABORTED -> BotExchangeResult.Aborted(it)
                OfferState.FINISHED -> BotExchangeResult.Finished(it)
            }
        }
        ended()?.let { return it }
        open().let { if (it != BotExchangeResult.Opened) return it }
        val screen = screen() ?: return failed(BotExchangeFailure.INTERRUPTED)
        try {
            // The walk takes a while, and the slot may hold another offer by now.
            if (offers().none { it.id == offer.id }) return failed(BotExchangeFailure.NOTHING_TO_DO)
            ended()?.let { return it }
            val button = OptionButton("${ExchangeOffersInterface.SCREEN}.slot${slot + 1}.options").id(2)
            val result = ask(screen.session, { handler.widgets.clickButton(screen.id, button) }) { ended() != null }
            return ended() ?: result
        } finally {
            close()
        }
    }

    /**
     * Collects what every offer has ready at the desk, into the bank or the inventory.
     */
    suspend fun collect(toBank: Boolean = true): BotExchangeResult {
        if (!hasReady()) return failed(BotExchangeFailure.NOTHING_TO_DO)
        open().let { if (it != BotExchangeResult.Opened) return it }
        val screen = screen() ?: return failed(BotExchangeFailure.INTERRUPTED)
        try {
            val button = OptionButton("${ExchangeOffersInterface.SCREEN}.collect_options").id(if (toBank) 2 else 1)
            return collectWith(screen.session) { handler.widgets.clickButton(screen.id, button) }
        } finally {
            close()
        }
    }

    /**
     * If something waits to be collected that is ready for it.
     */
    fun hasReady(): Boolean {
        val offers = offers()
        if (offers.isEmpty()) return false
        val exchange = bot.world.exchange ?: return false
        return !exchange.isBusy && offers.any { (it.readyItems > 0 || it.readyCoins > 0) && exchange.isSaved(it.id) }
    }

    /**
     * Puts what waits into the bank through the collection box of [bank], which the bot is about to use. Without
     * anything waiting, which is the usual case, it does nothing and takes no time. When the box does not open or
     * something does not fit, the next try waits for a while.
     */
    internal suspend fun collectAtBank(bank: Entity, allowed: () -> Boolean = { true },
                                       local: Boolean = false): BotExchangeResult {
        if (bot.bank.isOpen || !hasReady() || System.currentTimeMillis() < bot.collectRetryAt) {
            return BotExchangeResult.Failed(BotExchangeFailure.NOTHING_TO_DO)
        }
        blocked()?.let { return it }
        val option = collectOption(bank)
        if (option == null || !ExchangeDesk.hasCollectionBox(bot)) {
            return BotExchangeResult.Failed(BotExchangeFailure.NOTHING_TO_DO)
        }
        val permitted = { allowed() && safe() }
        val policy = if (bank is Npc) Banking.BANKER_POLICY else null
        val clicked = when {
            local -> handler.interactions.interactLocallyWithin(option, bank, policy, permitted)
            policy != null -> handler.interactions.interact(option, bank, policy, permitted)
            else -> handler.interactions.interact(option, bank, permitted)
        }
        val box = if (clicked && waitFor(5.seconds) { box() != null }) box() else null
        if (box == null) {
            // A fight or the like says nothing about the box.
            if (permitted()) pauseCollecting()
            return failed(BotExchangeFailure.INTERRUPTED)
        }
        try {
            val button = ImportedWidgets.id("${CollectionBoxInterface.SCREEN}.bank")
            val result = collectWith(box.session) { handler.widgets.clickButton(box.id, button) }
            val full = box.session.lastRefusal
            if (full == ExchangeRefusal.BANK_FULL || full == ExchangeRefusal.INVENTORY_FULL) pauseCollecting()
            return result
        } finally {
            close()
        }
    }

    private fun pauseCollecting() {
        bot.collectRetryAt = System.currentTimeMillis() + RETRY_MILLIS
    }

    /**
     * Closes the screens of the exchange.
     */
    fun close() {
        if (screen() != null || box() != null) bot.overlays.closeWindows()
    }

    private suspend fun collectWith(session: ExchangeSession, click: () -> Boolean): BotExchangeResult {
        val waiting = offers().filter { it.readyItems > 0 || it.readyCoins > 0 }
        val kinds = waiting.flatMapTo(linkedSetOf()) { listOf(it.itemId, noted(it.itemId)) }
        kinds += COINS
        fun owned() = kinds.associateWith {
            bot.inventory.computeAmountForId(it).toLong() + bot.bank.computeAmountForId(it)
        }
        val before = owned()
        val result = ask(session, click) { owned() != before }
        val gained = owned().mapValues { (id, amount) -> amount - before.getValue(id) }.filterValues { it > 0 }
        // The next offer of the same side starts at what one that traded all of it was at.
        // A merchant prices by what it sells for by hand, not by what it traded at here.
        if (gained.isNotEmpty() && !BotExchangeMerchant.trades(bot)) {
            for (offer in waiting) {
                if (offer.remaining == 0) BotExchangePricing.traded(bot, offer.type, offer.itemId, offer.price)
            }
        }
        // What was bought stays off the exchange for a while. What an ended sale gives back was not bought.
        for (offer in waiting) {
            if (offer.type == OfferType.BUY && offer.readyItems > 0 &&
                (offer.itemId in gained || noted(offer.itemId) in gained)) BotExchangeKeep.bought(bot, offer.itemId)
        }
        return if (gained.isEmpty()) result else BotExchangeResult.Collected(gained)
    }

    private suspend fun place(type: OfferType, item: Int, quantity: Int, price: Int): BotExchangeResult {
        open().let { if (it != BotExchangeResult.Opened) return it }
        val screen = screen() ?: return failed(BotExchangeFailure.INTERRUPTED)
        val session = screen.session
        val name = ExchangeOffersInterface.SCREEN
        fun stopped(step: String): BotExchangeResult {
            bot.log("Grand Exchange: stopped at $step.")
            return failed(BotExchangeFailure.INTERRUPTED)
        }
        fun press(button: String) = handler.widgets.clickButton(screen.id, ImportedWidgets.id("$name.$button"))
        try {
            val slot = ExchangeOffersInterface.freeSlot(offers())
                ?: return failed(BotExchangeFailure.NO_FREE_SLOT)
            bot.naturalMicroDelay()
            val side = if (type == OfferType.BUY) "buy" else "sell"
            if (!press("slot${slot + 1}.$side") || !await { session.type == type && session.slot == slot }) {
                return stopped("the slot")
            }
            bot.naturalMicroDelay()
            if (type == OfferType.BUY) {
                if (!type(item) { session.itemId == item }) return stopped("the item")
            } else {
                val index = indexOf(item) ?: return refused(ExchangeRefusal.NOT_ENOUGH_ITEMS)
                val grid = ImportedWidgets.id("${ExchangeOffersInterface.ITEMS}.items")
                val id = bot.inventory[index]!!.id
                if (!handler.widgets.clickContainerAction(screen.id, grid, 1, index, id) ||
                    !await { session.itemId == item }) return stopped("the item")
            }
            if (session.quantity != quantity) {
                bot.naturalMicroDelay()
                if (!press("detail.setup.quantity_type") || !type(quantity) { session.quantity == quantity }) {
                    return stopped("the quantity")
                }
            }
            if (session.price != price) {
                bot.naturalMicroDelay()
                if (!press("detail.setup.price_type") || !type(price) { session.price == price }) {
                    return stopped("the price")
                }
            }
            bot.naturalMicroDelay()
            val before = everyOffer().mapTo(HashSet()) { it.id }
            fun placed() = offers().find { it.id !in before }
            // Saved before "Confirm", for a try after this one is cut off.
            bot.exchangeOrder = (orderOf(type, item, quantity, price) + now().toString() + before.joinToString(","))
                .joinToString(" ")
            // A sale far below the guide price is asked about. The answer ends the question, so every try asks for it.
            val result = ask(session, {
                var sent = true
                if (!screen.detail.isAsking) {
                    sent = press("detail.confirm.confirm")
                    waitFor(5.seconds) {
                        placed() != null || screen.detail.isAsking || session.lastRefusal != null || !session.isOpen
                    }
                }
                sent && (!screen.detail.isAsking || safe() && press("detail.warning.yes"))
            }) { placed() != null }
            val answer = placed()?.let { BotExchangeResult.Placed(it) } ?: result
            bot.exchangeOrder = ""
            return answer
        } finally {
            close()
        }
    }

    /**
     * Clicks until [done] or a refusal that another try does not help against. Right after a change the exchange is
     * not available until the change is on the disk, so that is tried again a tick later.
     *
     * @return Why it was not done. It means nothing once [done].
     */
    private suspend fun ask(session: ExchangeSession, click: suspend () -> Boolean,
                            done: () -> Boolean): BotExchangeResult {
        repeat(UNAVAILABLE_ATTEMPTS) {
            session.lastRefusal = null
            if (!safe() || !click()) return failed(BotExchangeFailure.INTERRUPTED)
            waitFor(5.seconds) { done() || session.lastRefusal != null || !session.isOpen }
            if (done()) return BotExchangeResult.Opened
            when (val refusal = session.lastRefusal) {
                null -> return failed(BotExchangeFailure.INTERRUPTED)
                ExchangeRefusal.UNAVAILABLE -> delay(TICK)
                ExchangeRefusal.NO_FREE_SLOT -> return failed(BotExchangeFailure.NO_FREE_SLOT)
                ExchangeRefusal.BANK_PIN -> return failed(BotExchangeFailure.BANK_PIN)
                else -> return refused(refusal)
            }
        }
        return failed(BotExchangeFailure.UNAVAILABLE)
    }

    /** Waits for something that a click does to the open screen. */
    private suspend fun await(done: () -> Boolean): Boolean {
        waitFor(5.seconds) { done() || screen() == null }
        return done() && safe()
    }

    /** Answers the number prompt that a click opens. */
    private suspend fun type(value: Int, done: () -> Boolean): Boolean {
        if (!await { NumberInput::class in bot.overlays }) return false
        bot.naturalMicroDelay()
        return safe() && handler.widgets.enterAmount(value) && await(done)
    }

    /** Takes what is missing for a sale out of a bank. */
    private suspend fun fetch(item: Int, quantity: Int): BotExchangeResult? {
        blocked()?.let { return it }
        val kept = if (noted(item) != item || ItemDefinition.ALL.retrieve(item).isStackable) 1
        else (quantity - carried(item)).toInt()
        if (kept > bot.inventory.capacity()) return refused(ExchangeRefusal.INVENTORY_FULL)
        if (!handler.banking.travelToBankOpen() || !bot.bank.isOpen) return failed(BotExchangeFailure.NO_PATH)
        val note = noted(item)
        try {
            val missing = quantity - carried(item)
            val slots = slotsFor(note, missing)
            if (bot.inventory.computeRemainingSize() < slots &&
                !handler.banking.depositInventory(setOf(item, note, COINS))) return failed(BotExchangeFailure.INTERRUPTED)
            // A part of it is of no use, so without room for all of it nothing is taken.
            if (bot.inventory.computeRemainingSize() < slots) return refused(ExchangeRefusal.INVENTORY_FULL)
            if (missing > 0) {
                handler.banking.clickBankingMode(note != item)
                handler.banking.withdraw(Item(item, missing.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()))
                handler.banking.clickBankingMode(false)
            }
        } finally {
            bot.overlays.closeWindows()
        }
        bot.naturalDelay()
        return if (carried(item) >= quantity) null else refused(ExchangeRefusal.INVENTORY_FULL)
    }

    /** The free slots that [amount] more of an item takes. */
    private fun slotsFor(id: Int, amount: Long): Int = when {
        amount <= 0 -> 0
        !ItemDefinition.ALL.retrieve(id).isStackable -> amount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        bot.inventory.contains(id) -> 0
        else -> 1
    }

    /** The clerks that the bot can see. */
    private fun clerks(): Collection<Npc> {
        val ids = CLERKS.mapTo(HashSet()) { ImportedNpcs.npc(it) }
        return world.locator.findViewableNpcs(bot) { it.id in ids }
    }

    /**
     * A clerk and a tile to be served from, the one with the fewest players on it, so that bots do not all stand on
     * one tile.
     */
    private fun chooseStand(): Pair<Npc, Position>? {
        val stands = clerks().flatMap { clerk ->
            handler.interactions.interactionStands(clerk, Banking.BANKER_POLICY)
                .filter { it.x !in DESKS_X || it.y !in DESKS_Y }
                .filter { !world.collisionManager.isBlocked(it, false) }
                .map { clerk to it }
        }
        val crowd = world.locator.findViewablePlayers(bot) { it !== bot }.groupingBy { it.position }.eachCount()
        return stands.shuffled().minByOrNull { (_, stand) -> crowd[stand] ?: 0 }
    }

    private fun screen() = bot.overlays[ExchangeOffersInterface::class]?.takeIf { it.session.isOpen }

    private fun box() = bot.overlays[CollectionBoxInterface::class]?.takeIf { it.session.isOpen }

    private fun safe(): Boolean = bot.state == EntityState.ACTIVE && bot.isAlive &&
        !bot.client.isPendingLogout && ActionSafety.NON_COMBAT.allows(bot)

    /** Why the bot must not even begin. */
    private fun blocked(): BotExchangeResult? = when {
        !BotExchangeStock.usable(bot) -> failed(BotExchangeFailure.CLOSED)
        bot.bankPin.isNotEmpty() -> failed(BotExchangeFailure.BANK_PIN)
        bot.inWilderness() -> refused(ExchangeRefusal.WILDERNESS)
        !safe() -> failed(BotExchangeFailure.INTERRUPTED)
        else -> null
    }

    private fun refusalOf(item: Int, quantity: Int, price: Int): BotExchangeResult? {
        blocked()?.let { return it }
        return when {
            item == COINS -> refused(ExchangeRefusal.COINS)
            !ItemDefinition.isIdValid(item) || !ItemExchangeDefinition.canTrade(item) ||
                item in AncientArtefact.SELLABLE ->
                refused(ExchangeRefusal.NOT_LISTED)
            quantity < 1 -> refused(ExchangeRefusal.QUANTITY)
            price < 1 -> refused(ExchangeRefusal.PRICE)
            quantity.toLong() * price > Int.MAX_VALUE -> refused(ExchangeRefusal.TOO_EXPENSIVE)
            ExchangeOffersInterface.freeSlot(offers()) == null -> failed(BotExchangeFailure.NO_FREE_SLOT)
            else -> null
        }
    }

    private fun failed(reason: BotExchangeFailure): BotExchangeResult {
        bot.log("Grand Exchange: ${reason.name}.")
        return BotExchangeResult.Failed(reason)
    }

    private fun refused(refusal: ExchangeRefusal): BotExchangeResult {
        bot.log("Grand Exchange refused: ${refusal.name}.")
        return BotExchangeResult.Failed(BotExchangeFailure.REFUSED, refusal)
    }

    private fun unnoted(id: Int): Int =
        ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)

    private fun noted(id: Int): Int =
        ItemDefinition.ALL.get(id).map { it.notedId.orElse(id) }.orElse(id)

    /** What the inventory has of an item to sell, notes included. */
    private fun carried(item: Int): Long {
        val kinds = setOf(item, noted(item))
        return bot.inventory.sumOf { if (it != null && it.id in kinds && !it.isDynamic) it.amount.toLong() else 0L }
    }

    private fun indexOf(item: Int): Int? {
        val kinds = setOf(item, noted(item))
        return (0 until bot.inventory.capacity()).firstOrNull {
            val held = bot.inventory[it]
            held != null && held.id in kinds && !held.isDynamic
        }
    }

    /** The click of "Collect" on a bank, or `null` for a bank without it. */
    private fun collectOption(bank: Entity): Int? = when (bank) {
        is GameObject -> OBJECT_COLLECT.takeIf { bank.def().actions.getOrNull(2) == "Collect" }
        is Npc -> NPC_COLLECT.takeIf { bank.def().actions.getOrNull(3) == "Collect" }
        else -> null
    }

    private companion object {
        const val COINS = 995

        /** The Old School numbers of the four clerks. */
        val CLERKS = 2148..2151

        /** The inside of the ring of desks, where only the clerks and bankers stand. */
        val DESKS_X = 3163..3166
        val DESKS_Y = 3488..3491

        /** The click of "Exchange" on a clerk, which is its second option. */
        const val CLERK_EXCHANGE = 2

        /** The clicks of "Collect", the third option of a bank object and the third option of a banker. */
        const val OBJECT_COLLECT = 3
        const val NPC_COLLECT = 4

        const val OPEN_ATTEMPTS = 3

        /** How close to the desks a walk from far away ends before a clerk is chosen. */
        const val ARRIVAL_RADIUS = 3
        const val UNAVAILABLE_ATTEMPTS = 5
        const val RETRY_MILLIS = 10 * 60_000L

        /** How long a saved order waits to be asked for again. */
        const val ORDER_MILLIS = 60 * 60_000L
        val TICK = 600.milliseconds

        var Bot.collectRetryAt by Attr.long()

        /** The order whose answer the bot has not had, as "type item quantity price time ids", or empty. */
        var Bot.exchangeOrder by Attr.string().persist("bot_exchange_order")
    }
}
