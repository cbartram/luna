package engine.exchange

import api.item.charge.ChargedWeapons
import engine.controllers.Controllers.inWilderness
import engine.trade.ConfirmTradeInterface
import engine.trade.OfferTradeInterface
import engine.trade.snapshotForPersistence
import game.content.duelArena.DuelArena
import game.content.duelArena.DuelController
import io.luna.game.model.EntityState
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Bank
import io.luna.game.model.item.Item
import io.luna.game.model.item.ItemContainer
import io.luna.game.model.mob.MobDeathAction
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.controller.PlayerController
import io.luna.game.persistence.PlayerData
import org.apache.logging.log4j.LogManager

/**
 * Moves items and coins between a player and the exchange. Only [ExchangeSession] calls it.
 *
 * The player's save and the exchange's log are two files, so the player save journal ties them together. Placing and
 * collecting each happen in one call on the game thread, in these steps:
 *
 * 1. Everything is checked, and the new inventory and bank are worked out on copies.
 * 2. They are installed, the player's save data is taken, and the exchange makes the change. The exchange keeps that
 *    change, and all later ones, off its disk. If the change was not made, the inventory and bank are put back.
 * 3. The save data and the change's line are staged in the journal as one group.
 *
 * Then, on other threads: the journal is replaced in one step with both; only then is the change released to the
 * exchange's log, and the save written to the player's account; the journal forgets the save once the account has it, and
 * the change once the log has it.
 *
 * If the server dies, the next start finds:
 *
 * * Before the journal was replaced: the items are where they were before, in the save, and the exchange has not heard of
 *   the change. Every account write replaces the journal first, so no save with a later state can be on the disk, not
 *   after an autosave, a logout or a trade either, and a journal that cannot be written stops them all.
 * * After it: the journal has the change and the player's save data, or a newer save of that account. The change is
 *   applied unless the log has its number, in the order of the numbers of all accounts, and the save is written. Neither
 *   leaves the journal before its own file has it, and applying or writing it twice changes nothing.
 *
 * A newer save that replaces the older one in the journal was taken from the same player later, so it holds the movement
 * as well. The changes do not hang on the saves and stay. Two actions in one tick stage two changes and the newest save.
 *
 * @author cbartram
 */
internal object ExchangeTransfers {

    private val logger = LogManager.getLogger()

    internal const val COINS = 995

    /**
     * Why this player may not move items to or from the exchange now, or `null`. These are the times at which a bank
     * cannot be used either.
     */
    fun blocked(player: Player): ExchangeRefusal? = when {
        player.isEventBot || player is Bot && player.isTemporary -> ExchangeRefusal.ACCOUNT
        player.state != EntityState.ACTIVE || player.world.playerMap[player.username] !== player ->
            ExchangeRefusal.SESSION_ENDED
        player.world.logoutService.isSavePending(player.username) -> ExchangeRefusal.LOGGING_OUT
        player.health <= 0 || player.actions.first(MobDeathAction::class.java) != null -> ExchangeRefusal.DEAD
        player.overlays.has(OfferTradeInterface::class.java) ||
            player.overlays.has(ConfirmTradeInterface::class.java) -> ExchangeRefusal.TRADING
        player.controllers.primary is DuelController ||
            player.overlays.has(DuelArena.DuelInterface::class.java) -> ExchangeRefusal.DUELING
        player.inWilderness() -> ExchangeRefusal.WILDERNESS
        // Minigames, jail, cutscenes and the like each run with a controller of their own.
        player.controllers.primary.javaClass != PlayerController::class.java -> ExchangeRefusal.ELSEWHERE
        else -> null
    }

    /**
     * The check of the bank, which buying and collecting have to pass wherever the coins and items come from or go to.
     * It is asked before anything is counted or looked at, so that no answer tells what the bank holds. A player with a
     * PIN that has not been entered fails it, and gets the keypad. Selling and aborting give the player nothing and do
     * not ask.
     */
    private fun unlocked(player: Player): Boolean = player.bank.passesOpenCheck()

    fun place(service: ExchangeService, player: Player, type: OfferType, itemId: Int, quantity: Int, price: Int,
              slot: Int?): ExchangeResult {
        if (!service.isRunning || service.isBusy) return refused(ExchangeRefusal.UNAVAILABLE)
        if (!service.isEnabled) return refused(ExchangeRefusal.CLOSED)
        blocked(player)?.let { return refused(it) }
        if (type == OfferType.BUY && !unlocked(player)) return refused(ExchangeRefusal.BANK_PIN)
        val item = unnoted(itemId)
        if (item == COINS) return refused(ExchangeRefusal.COINS)

        // Trades of older offers whose limit is back happen now, and not as a part of this offer.
        service.renewBuyLimits()
        val name = player.username
        service.refusalOf(name, item, quantity, price, slot)?.let { return refused(of(it)) }

        val inventory = player.inventory.workingCopy()
        var bank: Bank? = null
        if (type == OfferType.SELL) {
            val note = ItemDefinition.ALL.retrieve(item).notedId.orElse(item)
            val kinds = listOf(note, item).distinct()
            if (kinds.sumOf { count(inventory, it) } < quantity) {
                val own = player.inventory.filter { it != null && it.isDynamic && unnoted(it.id) == item }
                return refused(when {
                    own.any { ChargedWeapons.unchargingHelps(it) } -> ExchangeRefusal.CHARGED
                    own.isNotEmpty() -> ExchangeRefusal.HAS_OWN_DATA
                    else -> ExchangeRefusal.NOT_ENOUGH_ITEMS
                })
            }
            var left = quantity
            for (kind in kinds) {
                val taken = minOf(left.toLong(), count(inventory, kind)).toInt()
                if (taken > 0 && !take(inventory, kind, taken)) return refused(ExchangeRefusal.FAILED)
                left -= taken
            }
            if (left != 0) return refused(ExchangeRefusal.FAILED)
        } else {
            val cost = quantity.toLong() * price
            val carried = minOf(cost, count(inventory, COINS))
            val banked = cost - carried
            if (banked > 0) {
                if (count(player.bank, COINS) < banked) return refused(ExchangeRefusal.NOT_ENOUGH_COINS)
                val copy = player.bank.workingCopy()
                if (!take(copy, COINS, banked.toInt())) return refused(ExchangeRefusal.FAILED)
                bank = copy
            }
            if (carried > 0 && !take(inventory, COINS, carried.toInt())) return refused(ExchangeRefusal.FAILED)
        }

        val before = service.offersOf(name).map { it.id }.toSet()
        val made = { service.offersOf(name).find { it.id !in before } }
        var offer: ExchangeOffer? = null
        var answer: Result<GrandExchange.PlaceResult>? = null
        transfer(service, player, inventory, bank, { offer = made(); offer != null }) {
            service.place(name, type, item, quantity, price, slot).also { answer = it.result }
        }
        answer?.exceptionOrNull()?.let { logger.error("Placing an offer of {} failed.", name, it) }
        offer?.let { return ExchangeResult.Placed(it) }
        val refusal = answer?.getOrNull() as? GrandExchange.PlaceResult.Refused
        return refused(refusal?.let { of(it.reason) } ?: ExchangeRefusal.FAILED)
    }

    fun abort(service: ExchangeService, player: Player, slot: Int): ExchangeResult {
        if (!service.isRunning) return refused(ExchangeRefusal.UNAVAILABLE)
        val name = player.username
        val offer = service.offersOf(name).find { it.slot == slot } ?: return refused(ExchangeRefusal.NO_OFFER)
        if (offer.state != OfferState.OPEN) return refused(ExchangeRefusal.NOT_OPEN)
        if (!service.abort(name, offer.id)) return refused(ExchangeRefusal.UNAVAILABLE)
        return ExchangeResult.Aborted(service.offer(offer.id) ?: offer)
    }

    fun collect(service: ExchangeService, player: Player, slot: Int, toBank: Boolean, asItems: Boolean,
                wantItems: Boolean, wantCoins: Boolean): ExchangeResult {
        if (!service.isRunning || service.isBusy) return refused(ExchangeRefusal.UNAVAILABLE)
        blocked(player)?.let { return refused(it) }
        if (!unlocked(player)) return refused(ExchangeRefusal.BANK_PIN)
        val name = player.username
        val offer = service.offersOf(name).find { it.slot == slot } ?: return refused(ExchangeRefusal.NO_OFFER)
        val readyItems = if (wantItems) offer.readyItems else 0
        val readyCoins = if (wantCoins) offer.readyCoins else 0L
        if (readyItems == 0 && readyCoins == 0L) return refused(ExchangeRefusal.NOTHING_TO_COLLECT)
        if (!service.isSaved(offer.id)) return refused(ExchangeRefusal.UNAVAILABLE)

        val inventory = player.inventory.workingCopy()
        val bank = if (toBank) player.bank.workingCopy() else null
        val target: ItemContainer = bank ?: inventory
        var items = 0
        if (readyItems > 0) {
            val definition = ItemDefinition.ALL.retrieve(offer.itemId)
            val noted = definition.notedId
            val asNotes = bank == null && !asItems && readyItems > 1 && !definition.isStackable && noted.isPresent
            items = give(target, if (asNotes) noted.asInt else offer.itemId, readyItems)
        }
        val coins = if (readyCoins > 0) {
            give(target, COINS, minOf(readyCoins, Int.MAX_VALUE.toLong()).toInt()).toLong()
        } else {
            0L
        }
        if (items == 0 && coins == 0L) {
            return refused(if (toBank) ExchangeRefusal.BANK_FULL else ExchangeRefusal.INVENTORY_FULL)
        }

        var answer: Result<Boolean>? = null
        var done = false
        val given = {
            // The answer says it, unless the exchange threw, after which the offer shows how far it got.
            done = answer?.getOrNull() ?: service.offer(offer.id).let {
                it == null || it.readyItems != offer.readyItems || it.readyCoins != offer.readyCoins
            }
            done
        }
        transfer(service, player, inventory, bank, given) {
            service.collect(name, offer.id, items, coins).also { answer = it.result }
        }
        answer?.exceptionOrNull()?.let { logger.error("Collecting an offer of {} failed.", name, it) }
        return if (done) ExchangeResult.Collected(items, coins, service.offer(offer.id))
        else refused(ExchangeRefusal.UNAVAILABLE)
    }

    /**
     * Installs the prepared inventory and bank, makes the change of the exchange and journals it with the player's save.
     * Unless [made] says that the exchange changed, the inventory and bank are put back, also after an exception.
     */
    private fun transfer(service: ExchangeService, player: Player, inventory: ItemContainer, bank: Bank?,
                         made: () -> Boolean, change: () -> Held<*>) {
        val inventoryBefore = player.inventory.workingCopy()
        val bankBefore = bank?.let { player.bank.workingCopy() }
        var save: PlayerData? = null
        var held: Held<*>? = null
        try {
            install(player, inventory, bank)
            save = snapshotForPersistence(player)
            held = change()
        } finally {
            // Also after an exception: whatever the exchange did decides where the items are.
            if (made()) {
                journal(service, player, save, held)
            } else {
                held?.release()
                install(player, inventoryBefore, bankBefore)
            }
        }
    }

    /**
     * Stages the save and the change together, and lets the change go to the log only once the journal has both.
     */
    private fun journal(service: ExchangeService, player: Player, save: PlayerData?, held: Held<*>?) {
        val persistence = player.world.persistenceService
        val changes = held?.changes ?: emptyList()
        val written = persistence.journalExchange(save, changes)
        held?.releaseWhen(written)
        held?.written?.thenRun { persistence.forgetExchangeChanges(changes) }
        service.awaitJournal(written) { persistence.retryExchangeJournalAsync() }
    }

    private fun install(player: Player, inventory: ItemContainer, bank: Bank?) {
        if (bank == null) player.inventory.replaceContents(inventory)
        else player.inventory.replaceContents(inventory, player.bank, bank)
    }

    /** How many plain ones of an item a container has. */
    private fun count(container: ItemContainer, itemId: Int): Long =
        container.sumOf { if (it != null && it.id == itemId && !it.isDynamic) it.amount.toLong() else 0L }

    /** Takes exactly [amount], or nothing. */
    private fun take(container: ItemContainer, itemId: Int, amount: Int): Boolean {
        val before = count(container, itemId)
        var index = 0
        while (index < container.capacity() &&
            container.get(index).let { it == null || it.id != itemId || it.isDynamic }) index++
        if (index == container.capacity()) return false
        return container.removeExactly(index, Item(itemId, amount)) &&
            before - count(container, itemId) == amount.toLong()
    }

    /** Adds as many of [amount] as fit, and says how many that were. */
    private fun give(container: ItemContainer, itemId: Int, amount: Int): Int {
        val fits = container.computeAddableAmount(Item(itemId, amount))
        if (fits <= 0) return 0
        val before = count(container, itemId)
        container.add(Item(itemId, fits))
        return (count(container, itemId) - before).toInt()
    }

    private fun unnoted(itemId: Int): Int =
        if (!ItemDefinition.isIdValid(itemId)) itemId
        else ItemDefinition.ALL.get(itemId).map { it.unnotedId.orElse(itemId) }.orElse(itemId)

    private fun refused(reason: ExchangeRefusal) = ExchangeResult.Refused(reason)

    private fun of(refusal: GrandExchange.Refusal): ExchangeRefusal = when (refusal) {
        GrandExchange.Refusal.QUANTITY -> ExchangeRefusal.QUANTITY
        GrandExchange.Refusal.PRICE -> ExchangeRefusal.PRICE
        GrandExchange.Refusal.TOO_EXPENSIVE -> ExchangeRefusal.TOO_EXPENSIVE
        GrandExchange.Refusal.NOT_LISTED -> ExchangeRefusal.NOT_LISTED
        GrandExchange.Refusal.NO_FREE_SLOT -> ExchangeRefusal.NO_FREE_SLOT
        GrandExchange.Refusal.SLOT_UNAVAILABLE -> ExchangeRefusal.SLOT_UNAVAILABLE
        GrandExchange.Refusal.UNAVAILABLE -> ExchangeRefusal.UNAVAILABLE
    }
}
