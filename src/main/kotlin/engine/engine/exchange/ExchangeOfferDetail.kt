package engine.exchange

import api.item.charge.ChargedWeapons
import api.predef.ext.*
import api.widget.BarColour
import api.widget.OptionButton
import api.widget.ProgressBar
import engine.exchange.ExchangeOffersInterface.Companion.SCREEN
import io.luna.Luna
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.NumberInput
import io.luna.game.model.mob.varp.Varp
import io.luna.net.msg.out.VarpMessageWriter
import io.luna.net.msg.out.WidgetItemsMessageWriter
import io.luna.net.msg.out.WidgetPositionMessageWriter
import io.luna.net.msg.out.WidgetVisibilityMessageWriter
import io.luna.util.parser.impl.ImportedWidgets
import java.text.NumberFormat
import java.util.Locale

/**
 * What the window of the Grand Exchange shows of one offer in place of its eight slots: setting an offer up, or what has
 * become of a placed one. It is the layer `detail` of the screen `exchange_offers`.
 *
 * What is being set up is kept by the [ExchangeSession] of the screen, and only the session moves items and coins. Every
 * button looks at what is shown and at the offer itself, so a click that comes too late does nothing. An amount that is
 * asked for is taken only while the same item of the same offer is still being set up.
 *
 * @author cbartram
 */
class ExchangeOfferDetail(private val screen: ExchangeOffersInterface) {

    private enum class Mode { SLOTS, SETUP, STATUS }

    /** An offer that was being set up when the Bank PIN was asked for. */
    private data class Draft(val slot: Int, val type: OfferType, val itemId: Int, val quantity: Int, val price: Int)

    /** What the status screen was last sent. */
    private data class Status(val offer: ExchangeOffer, val saved: Boolean)

    private var mode = Mode.SLOTS

    /** The id of the offer whose status is shown. */
    private var viewed = 0L

    /** If the player is being asked whether to sell far below the guide price. */
    private var warned = false

    /** If the question about a low price is on the screen. */
    internal val isAsking: Boolean
        get() = warned

    /** Changes whenever an earlier number prompt is no longer to be answered. */
    private var generation = 0

    private var drawn: Status? = null

    private val session: ExchangeSession
        get() = screen.session

    private val player: Player
        get() = session.player

    /** If an offer is shown in place of the slots. */
    val isShown: Boolean
        get() = mode != Mode.SLOTS

    /**
     * Sends the window as showing the eight slots.
     */
    fun showSlots() {
        mode = Mode.SLOTS
        generation++
        visible("detail", false)
        visible("slots", true)
        text("title", "Grand Exchange")
        clearHint()
    }

    /**
     * Ends the question of a number prompt, and takes away what was to be typed. The client closes its prompt with every
     * click on an option and says nothing about it, so each button calls this first.
     */
    fun dropQuestion() {
        generation++
        clearHint()
    }

    private fun clearHint() = text("detail.hint", "")

    /**
     * The arrow back.
     */
    fun back() {
        if (!session.isOpen || !isShown) return
        session.setUp(OfferType.BUY)
        session.type = null
        showSlots()
        screen.draw()
    }

    /**
     * Begins an offer in [slot]. A buy offer asks for its item at once.
     */
    fun setUp(slot: Int, type: OfferType) {
        if (!session.isOpen || takesNone()) return
        begin(slot, type)
        if (type == OfferType.BUY) askItem()
    }

    /**
     * Sets up an offer with everything filled in.
     */
    fun fill(slot: Int, type: OfferType, itemId: Int, price: Int, quantity: Int) {
        if (!session.isOpen || takesNone()) return
        begin(slot, type)
        session.itemId = itemId
        session.quantity = quantity
        session.price = price
        changed()
    }

    /**
     * Shows the offer in [slot] and what has become of it.
     */
    fun view(slot: Int) {
        if (!session.isOpen) return
        val offer = session.offer(slot) ?: return screen.draw()
        mode = Mode.STATUS
        generation++
        viewed = offer.id
        session.slot = slot
        session.type = null
        drawn = null
        enter("Offer status")
        visible("detail.setup", false)
        visible("detail.confirm", false)
        visible("detail.warning", false)
        visible("detail.status", true)
        refresh()
    }

    /**
     * "Offer" on an item of the inventory: sets up its sale, in the slot that is being set up or else in a free one.
     */
    fun offerItem(index: Int, itemId: Int) {
        if (!session.isOpen || index !in 0 until player.inventory.capacity()) return
        val item = player.inventory[index]
        if (item == null || item.id != itemId) return
        val base = unnoted(itemId)
        val refusal = when {
            ChargedWeapons.unchargingHelps(item) { refusalOf(unnoted(it.id)) == null } -> ExchangeRefusal.CHARGED
            item.isDynamic -> ExchangeRefusal.HAS_OWN_DATA
            else -> refusalOf(base)
        }
        if (refusal != null) return tell(refusal)
        if (takesNone()) return
        val slot = session.slot?.takeIf { mode == Mode.SETUP } ?: screen.freeSlot()
            ?: return tell(ExchangeRefusal.NO_FREE_SLOT)
        begin(slot, OfferType.SELL)
        choose(base)
    }

    /**
     * "Choose item" on the item box of a buy offer.
     */
    fun chooseItem() {
        if (session.isOpen && mode == Mode.SETUP && session.type == OfferType.BUY) askItem()
    }

    /**
     * Adds to the quantity, or takes from it. It stays from 1 to the largest amount.
     */
    fun addQuantity(amount: Int) = edit {
        session.quantity = (session.quantity.toLong() + amount).coerceIn(1, MAX).toInt()
    }

    /**
     * "+1K" for a buy offer, and "All" for a sale.
     */
    fun addThousandOrAll() = edit { itemId ->
        if (session.type == OfferType.BUY) {
            session.quantity = (session.quantity + 1000L).coerceIn(1, MAX).toInt()
        } else {
            val carried = screen.carried(itemId).coerceAtMost(MAX).toInt()
            if (carried == 0) tell(ExchangeRefusal.NOT_ENOUGH_ITEMS) else session.quantity = carried
        }
    }

    /**
     * Raises the price by coins, or lowers it. It stays from 1 to the largest amount.
     */
    fun addPrice(coins: Int) = edit { session.price = price(session.price.toLong() + coins) }

    /**
     * Raises the price by a percentage of itself, or lowers it for a negative one, by at least 1 coin.
     */
    fun addPercent(percent: Int) = edit { movePrice(percent) }

    /**
     * The button of the player's own percentage. Without one yet it asks for it.
     */
    fun ownPercent(raise: Boolean) = edit {
        val percent = if (raise) player.exchangeRaisePercent else player.exchangeLowerPercent
        if (percent in PERCENTS) movePrice(if (raise) percent else -percent) else askPercent(raise)
    }

    /**
     * "Customise" on the button of the player's own percentage.
     */
    fun customisePercent(raise: Boolean) = edit { askPercent(raise) }

    fun guidePrice() = edit { itemId -> session.price = guide(itemId) }

    fun enterQuantity() = edit {
        ask(ASK_QUANTITY) { value ->
            if (value < 1) tell(ExchangeRefusal.QUANTITY) else edit { session.quantity = value }
        }
    }

    fun enterPrice() = edit {
        ask(ASK_PRICE) { value ->
            if (value < 1) tell(ExchangeRefusal.PRICE) else edit { session.price = value }
        }
    }

    /**
     * "Confirm". A sale below a tenth of the guide price is asked about first.
     */
    fun confirm() {
        if (!session.isOpen || mode != Mode.SETUP || warned) return
        val itemId = session.itemId
        if (session.type == OfferType.SELL && itemId != null && session.quantity > 0 && session.price > 0 &&
            session.price * 10L < guide(itemId)
        ) {
            warned = true
            visible("detail.confirm", false)
            visible("detail.warning", true)
            return
        }
        place()
    }

    /**
     * The answer to being asked about a low price.
     */
    fun answerWarning(sell: Boolean) {
        if (!session.isOpen || mode != Mode.SETUP || !warned) return
        warned = false
        visible("detail.warning", false)
        visible("detail.confirm", true)
        if (sell) place()
    }

    /**
     * "Abort offer" on the status screen.
     */
    fun abort() {
        val offer = shownOffer() ?: return
        if (session.abort(offer.slot) is ExchangeResult.Aborted) {
            ExchangeOffersInterface.ABORTED.forEach(player::sendMessage)
        }
        refresh()
    }

    /**
     * Collects from one of the two boxes of the status screen. While the last change of the offer is not on the disk yet,
     * the boxes have no options, and nothing happens.
     *
     * @param items The box of the items, or else the one of the coins.
     * @param toBank Into the bank instead of the inventory.
     * @param asItems Keeps items as items instead of notes.
     */
    fun collect(items: Boolean, toBank: Boolean, asItems: Boolean = false) {
        val offer = shownOffer() ?: return
        if (!session.isSaved(offer.id)) return refresh()
        val result = session.collect(offer.slot, toBank, asItems, items, !items)
        if (result is ExchangeResult.Refused && result.reason == ExchangeRefusal.BANK_PIN) {
            val id = offer.id
            val slot = offer.slot
            ExchangeDesk.afterPin(player) { plr ->
                reopened(plr)?.takeIf { it.session.offer(slot)?.id == id }?.detail?.view(slot)
            }
            return
        }
        refresh()
    }

    /**
     * Sends what has changed of the offer whose status is shown, and goes back to the slots when it is gone.
     */
    fun refresh() {
        if (mode != Mode.STATUS || !screen.isOpen) return
        val offer = shownOffer() ?: return
        val status = Status(offer, session.isSaved(offer.id))
        if (status != drawn) {
            drawn = status
            drawStatus(status)
        }
    }

    /** The offer of the status screen, if it is still the one in its slot. Otherwise the slots are shown again. */
    private fun shownOffer(): ExchangeOffer? {
        if (!session.isOpen || mode != Mode.STATUS) return null
        val offer = session.slot?.let(session::offer)
        if (offer == null || offer.id != viewed) {
            showSlots()
            screen.draw()
            return null
        }
        return offer
    }

    private fun begin(slot: Int, type: OfferType) {
        session.setUp(type, slot)
        mode = Mode.SETUP
        generation++
        enter("Set up offer")
        visible("detail.status", false)
        visible("detail.setup", true)
        changed()
    }

    private fun enter(title: String) {
        text("title", "Grand Exchange: $title")
        visible("slots", false)
        visible("detail", true)
        clearHint()
    }

    /** Runs [change] if an offer with an item is being set up, and shows what came of it. */
    private fun edit(change: (itemId: Int) -> Unit) {
        val itemId = session.itemId
        if (!session.isOpen || mode != Mode.SETUP || itemId == null) return
        change(itemId)
        changed()
    }

    private fun choose(itemId: Int) {
        generation++
        session.itemId = itemId
        session.quantity = if (session.type == OfferType.BUY) 1 else screen.carried(itemId).coerceAtMost(MAX).toInt()
        session.price = guide(itemId)
        changed()
    }

    /**
     * Asks which item to buy, which is answered with its id. The client searches the items by name in place of the
     * number prompt. A client or cache without that search shows the prompt, and [ASK_ITEM] on the screen.
     */
    private fun askItem() {
        ask(ASK_ITEM, itemSearch = true) { value ->
            val refusal = refusalOf(unnoted(value))
            if (refusal != null) tell(refusal) else choose(unnoted(value))
        }
    }

    private fun askPercent(raise: Boolean) {
        ask(ASK_PERCENT) { value ->
            if (value !in PERCENTS) {
                player.sendMessage(BAD_PERCENT)
            } else {
                if (raise) player.exchangeRaisePercent = value else player.exchangeLowerPercent = value
                changed()
            }
        }
    }

    /**
     * Opens a number prompt, with [hint] on the screen to say what is to be typed. [itemSearch] marks the prompt as
     * one for an item, with a varp that the client reads and clears when the prompt arrives.
     */
    private fun ask(hint: String, itemSearch: Boolean = false, answer: (Int) -> Unit) {
        val asked = generation
        // Sent before the prompt, so that a client which shows the search can blank it.
        text("detail.hint", hint)
        player.overlays.open(object : NumberInput() {
            override fun onOpen(player: Player) {
                // Not Player.sendVarp: it keeps the value and sends it again when the player is set up anew. The client
                // clears the varp at the next prompt, so a repeated 1 would turn a later number prompt into the search.
                if (itemSearch) player.queue(VarpMessageWriter(Varp(ITEM_SEARCH_VARP, 1)))
            }

            override fun input(player: Player, value: Int) {
                if (screen.isOpen) clearHint()
                if (asked == generation && mode == Mode.SETUP && screen.isOpen && session.isOpen) answer(value)
            }
        })
    }

    private fun place() {
        val slot = session.slot ?: return
        val type = session.type ?: return
        val itemId = session.itemId
        val draft = itemId?.let { Draft(slot, type, it, session.quantity, session.price) }
        when (val result = session.confirm()) {
            is ExchangeResult.Placed -> {
                showSlots()
                screen.draw()
            }

            is ExchangeResult.Refused -> if (result.reason == ExchangeRefusal.BANK_PIN && draft != null) {
                ExchangeDesk.afterPin(player) { restore(it, draft) }
            }

            else -> Unit
        }
    }

    /** Puts back what was being set up, after the keypad of the Bank PIN took the place of the window. */
    private fun restore(plr: Player, draft: Draft) {
        val next = reopened(plr) ?: return
        val refusal = when {
            next.session.offer(draft.slot) != null -> ExchangeRefusal.SLOT_UNAVAILABLE
            else -> refusalOf(draft.itemId)
        }
        if (refusal != null) {
            plr.sendMessage(refusal.message)
            return
        }
        next.detail.fill(draft.slot, draft.type, draft.itemId, draft.price, draft.quantity)
    }

    private fun reopened(plr: Player): ExchangeOffersInterface? =
        if (ExchangeDesk.open(plr)) plr.overlays.getOverlay(ExchangeOffersInterface::class.java) else null

    /** Sends all of an offer that is being set up. */
    private fun changed() {
        val type = session.type ?: return
        val itemId = session.itemId
        warned = false
        visible("detail.warning", false)
        visible("detail.confirm", true)
        drawItem(type, itemId)
        val quantity = session.quantity
        val price = session.price
        text("detail.quantity", number(quantity.toLong()))
        text("detail.price", coins(price.toLong()))
        showTotal(total(type, itemId, quantity, price))
        text("detail.setup.quantity_more_text", if (type == OfferType.BUY) "+1K" else "All")
        text("detail.setup.price_own_down_text", "-${percentText(player.exchangeLowerPercent)}%")
        text("detail.setup.price_own_up_text", "+${percentText(player.exchangeRaisePercent)}%")
    }

    /** The total of an offer that is being set up, and what the sales tax says about it, if there is anything. */
    private fun total(type: OfferType, itemId: Int?, quantity: Int, price: Int): Pair<String, String?> {
        val total = quantity.toLong() * price
        val fee = if (type == OfferType.SELL && itemId != null) session.saleTax(itemId, price, quantity) else null
        return when (fee) {
            null -> coins(total) to null
            0L -> coins(total) to "(no fee expected)"
            else -> coins(total - fee) to "(${number(total)} - ${number(fee)} fee)"
        }
    }

    /** Puts the total on one bold line, or in two small lines when it is too long for that. */
    private fun showTotal(total: Pair<String, String?>) {
        val (amount, note) = total
        val line = if (note == null) amount else "$amount $note"
        val fits = BoldFont.width(line) <= TOTAL_WIDTH
        text("detail.total", if (fits) line else "")
        text("detail.total_long", if (fits) "" else "$amount\\n$note")
    }

    /** The item of the offer, with its name, description and guide price. */
    private fun drawItem(type: OfferType, itemId: Int?) {
        val item = itemId?.let { ItemDefinition.ALL.retrieve(it) }
        text("detail.type", if (type == OfferType.BUY) "Buy offer" else "Sell offer")
        visible("detail.buy", type == OfferType.BUY)
        visible("detail.sell", type == OfferType.SELL)
        visible("detail.choose", type == OfferType.BUY && mode == Mode.SETUP)
        items("detail.item", itemId?.let { Item(it) })
        text("detail.name", item?.name ?: CHOOSE)
        text("detail.description", item?.let { SmallFont.wrap(it.description, DESCRIPTION_WIDTH) } ?: "")
        val guide = itemId?.let { number(guide(it).toLong()) } ?: ""
        text("detail.guide", guide)
        // The coins in a hand stand left of the price, and out of sight without one.
        val offset = if (itemId == null) -GUIDE_AWAY else GUIDE_ICON_OFFSET - SmallFont.width(guide) / 2
        player.queue(WidgetPositionMessageWriter(id("detail.guide_icon"), offset, 0))
    }

    private fun drawStatus(status: Status) {
        val offer = status.offer
        drawItem(offer.type, offer.itemId)
        text("detail.quantity", number(offer.quantity.toLong()))
        text("detail.price", coins(offer.price.toLong()))
        showTotal(coins(offer.quantity.toLong() * offer.price) to null)
        text("detail.status.progress", progressText(offer))

        val bar = ProgressBar("$SCREEN.detail.status.bar", STATUS_BAR)
        when (offer.state) {
            OfferState.OPEN -> bar.show(player, BarColour.ORANGE, offer.filled.toLong(), offer.quantity.toLong())
            OfferState.FINISHED -> bar.show(player, BarColour.GREEN, 100)
            OfferState.ABORTED -> bar.show(player, BarColour.RED, 100)
        }
        visible("detail.status.abortable", offer.state == OfferState.OPEN)

        val coins = offer.readyCoins.coerceAtMost(MAX).toInt()
        items("detail.status.items", if (offer.readyItems > 0) Item(offer.itemId, offer.readyItems) else null)
        items("detail.status.coins", if (coins > 0) Item(ExchangeTransfers.COINS, coins) else null)
        val waiting = !status.saved && (offer.readyItems > 0 || offer.readyCoins > 0)
        text("detail.status.waiting", if (waiting) WAITING else "")

        val itemOptions = OptionButton("$SCREEN.detail.status.items_options")
        val definition = ItemDefinition.ALL.retrieve(offer.itemId)
        when {
            waiting || offer.readyItems == 0 -> itemOptions.showOnly(player)
            offer.readyItems > 1 && !definition.isStackable && definition.notedId.isPresent ->
                itemOptions.showAll(player)

            else -> itemOptions.showOnly(player, 2, 3)
        }
        val coinOptions = OptionButton("$SCREEN.detail.status.coins_options")
        if (waiting || coins == 0) coinOptions.showOnly(player) else coinOptions.showAll(player)
    }

    /** What has been traded, and for how much. A sale that was taxed also says what the tax was taken from. */
    private fun progressText(offer: ExchangeOffer): String {
        val buying = offer.type == OfferType.BUY
        val open = offer.state == OfferState.OPEN
        val have = if (open) "have " else ""
        val soFar = if (open) " so far" else ""
        val lines = arrayListOf(
            "You $have${if (buying) "bought" else "sold"} a total of ${number(offer.filled.toLong())}$soFar",
            "for ${coins(offer.coins)}.")
        if (!buying && offer.filled > 0 && session.saleTax(offer.itemId, offer.price, 1) != null) {
            lines += if (offer.tax > 0) taken(offer.coins + offer.tax, offer.tax) else "(no fee charged)"
        }
        return lines.joinToString("\\n")
    }

    /** What a sale brought before the tax, and the tax. The word "fee" is left out of a line that would be too long. */
    private fun taken(gross: Long, tax: Long): String {
        val amounts = "${number(gross)} - ${number(tax)}"
        val line = "($amounts fee)"
        return if (SmallFont.width(line) <= PROGRESS_WIDTH) line else "($amounts)"
    }

    private fun movePrice(percent: Int) {
        val price = session.price.toLong()
        val step = ((price * Math.abs(percent) + 50) / 100).coerceAtLeast(1)
        session.price = price(if (percent < 0) price - step else price + step)
    }

    private fun price(amount: Long): Int = amount.coerceIn(1, MAX).toInt()

    /** The guide price of an item. Looking at it creates no price for an item that has none. */
    private fun guide(itemId: Int): Int = price(player.world.economy.peekPrice(itemId))

    /** The item that a bank note stands for. Any other number is returned as it is, also one that is no item. */
    private fun unnoted(itemId: Int): Int =
        if (ItemDefinition.isIdValid(itemId)) ItemDefinition.ALL.retrieve(itemId).unnotedId.orElse(itemId) else itemId

    /** Why an unnoted item can't be offered, or `null`. */
    private fun refusalOf(itemId: Int): ExchangeRefusal? = when {
        itemId == ExchangeTransfers.COINS -> ExchangeRefusal.COINS
        !ItemDefinition.isIdValid(itemId) || !ItemExchangeDefinition.canTrade(itemId) -> ExchangeRefusal.NOT_LISTED
        else -> null
    }

    private fun tell(refusal: ExchangeRefusal) {
        player.sendMessage(refusal.message)
    }

    /** If no new offers are taken, in which case the player is told and nothing is set up. */
    private fun takesNone(): Boolean {
        if (session.takesOffers) return false
        tell(ExchangeRefusal.CLOSED)
        return true
    }

    private fun id(name: String) = ImportedWidgets.id("$SCREEN.$name")

    private fun text(name: String, value: String) = player.sendText(value, id(name))

    private fun visible(name: String, shown: Boolean) =
        player.queue(WidgetVisibilityMessageWriter(id(name), !shown))

    private fun items(name: String, item: Item?) =
        player.queue(WidgetItemsMessageWriter(id(name), arrayOf(item)))

    private fun percentText(percent: Int) = if (percent in PERCENTS) percent.toString() else "X"

    private fun number(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)

    private fun coins(amount: Long): String = number(amount) + if (amount == 1L) " coin" else " coins"

    companion object {

        /** The largest quantity, price and stack. */
        private const val MAX = Int.MAX_VALUE.toLong()

        /** The percentages that a player can choose for their own buttons. */
        val PERCENTS = 1..100

        /** The pixels of the progress bar of the status screen, `STATUS_BAR` of the packer. */
        const val STATUS_BAR = 290

        /** How wide the field of the total is. */
        private const val TOTAL_WIDTH = 412

        /** How wide a line of what has been traded may be. */
        const val PROGRESS_WIDTH = 280

        /** How wide a line of the description of an item may be. */
        const val DESCRIPTION_WIDTH = 296

        /** Where the icon of the guide price goes with a price of no width, from where it was packed. */
        private const val GUIDE_ICON_OFFSET = 46

        /** An offset that puts the icon outside the window. */
        private const val GUIDE_AWAY = 200

        const val CHOOSE = "Choose an item..."
        const val WAITING = "Please wait..."
        const val ASK_ITEM = "Type the id of the item that you want to buy."

        /** The varp that the client reads as: the next number prompt asks for an item. `ExchangeSearch` there. */
        const val ITEM_SEARCH_VARP = 715
        const val ASK_PERCENT = "Type your own percentage, from 1 to 100."
        const val ASK_QUANTITY = "Type the quantity."
        const val ASK_PRICE = "Type the price of each item."
        const val BAD_PERCENT = "The percentage has to be from 1 to 100."
    }
}
