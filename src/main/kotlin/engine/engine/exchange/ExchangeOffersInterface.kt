package engine.exchange

import api.predef.ext.*
import api.widget.BarColour
import api.widget.OptionButton
import api.widget.ProgressBar
import io.luna.Luna
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.InventoryOverlayInterface
import io.luna.game.task.Task
import io.luna.net.msg.out.WidgetItemsMessageWriter
import io.luna.net.msg.out.WidgetVisibilityMessageWriter
import io.luna.util.parser.impl.ImportedWidgets
import java.text.NumberFormat
import java.util.Locale

/**
 * The window of the Grand Exchange: the eight offer slots, each empty with a buy and a sell bag, or with an offer and
 * its progress, and in their place one offer while it is set up or looked at, see [detail]. Beside it the player's items
 * take the place of the tabs. These are the screens `exchange_offers` and `exchange_items` of
 * `data/tools/interfaces/screens.py`, so it can only be opened with a cache that has them, see [ExchangeDesk.open].
 *
 * Opening it sends every slot. After that it looks at the offers on every tick and sends what changed. Closing it, or
 * opening another window over it, ends its [session].
 *
 * A bot's click does not pass through the check that a player's click does, and an offer can change between two ticks, so
 * every click looks at the offer itself. A click on a slot whose offer is not the one that was shown only updates the
 * screen.
 *
 * @author cbartram
 */
class ExchangeOffersInterface(val session: ExchangeSession) :
    InventoryOverlayInterface(ImportedWidgets.id(SCREEN), ImportedWidgets.id(ITEMS)) {

    /** What a slot shows of its offer. */
    private data class Shown(val id: Long, val type: OfferType, val itemId: Int, val quantity: Int, val price: Int,
                             val filled: Int, val state: OfferState)

    /** What the client has of each slot, by its number from 0. `null` is an empty slot. */
    private val shown = arrayOfNulls<Shown>(SLOTS)

    private val player: Player
        get() = session.player

    private var watcher: Task? = null

    /** What the window shows of one offer. */
    val detail = ExchangeOfferDetail(this)

    override fun open(player: Player) {
        super.open(player)
        player.inventory.setSecondaryWidget(ImportedWidgets.id("$ITEMS.items"))
        player.inventory.updateSecondaryWidget(player)
        detail.showSlots()
        draw(all = true)
        watcher = object : Task(false, 1) {
            override fun execute() {
                when {
                    !isOpen -> cancel()
                    !session.isOpen -> player.overlays.closeWindows(false)
                    else -> {
                        draw()
                        detail.refresh()
                    }
                }
            }
        }.also { player.world.schedule(it) }
    }

    override fun onClose(player: Player) {
        watcher?.cancel()
        player.inventory.clearSecondaryWidget()
        session.close()
    }

    /**
     * Sends the slots that are not as the client has them.
     *
     * @param all Sends every slot in full, since the client and the server remember different things about an earlier
     * time that the screen was open.
     */
    fun draw(all: Boolean = false) {
        if (!isOpen) return
        val offers = session.offers().associateBy { it.slot }
        for (slot in 0 until SLOTS) {
            val offer = offers[slot]
            val now = offer?.let {
                Shown(it.id, it.type, it.itemId, it.quantity, it.price, it.filled, it.state)
            }
            val before = shown[slot]
            if (!all && now == before) continue
            val whole = all || now?.id != before?.id
            shown[slot] = now
            val name = "$SCREEN.slot${slot + 1}"
            if (whole) show(name, now)
            if (now != null) progress(name, now)
        }
    }

    /**
     * "History", which is there beside the slots and beside one offer.
     */
    fun history() {
        // The history counts its reach from where its owner stands, so a session that a move has ended leads nowhere.
        if (!session.isOpen) {
            player.overlays.closeWindows(false)
            return
        }
        detail.dropQuestion()
        ExchangeDesk.history(player)
    }

    /**
     * "Create Buy offer" and "Create Sell offer", the bags of an empty slot.
     */
    fun create(slot: Int, type: OfferType) {
        if (!atSlots()) return
        if (session.offer(slot) != null) return draw()
        ExchangeOfferScreen.setUp(session, slot, type)
    }

    /**
     * "View offer".
     */
    fun view(slot: Int) {
        clicked(slot) ?: return
        ExchangeOfferScreen.view(session, slot)
    }

    /**
     * "Abort offer". The session refuses it for an offer that has ended.
     */
    fun abort(slot: Int) {
        clicked(slot) ?: return
        if (session.abort(slot) is ExchangeResult.Aborted) {
            ABORTED.forEach(player::sendMessage)
            draw()
        }
    }

    /**
     * "Collect to inventory" and "Collect to bank", for every slot.
     */
    fun collect(toBank: Boolean) {
        if (!atSlots()) return
        val results = session.collectAll(toBank)
        if (results.any { it is ExchangeResult.Refused && it.reason == ExchangeRefusal.BANK_PIN }) {
            ExchangeDesk.afterPin(player) { ExchangeDesk.open(it) }
        }
        draw()
    }

    /**
     * "Repeat Offer": the last offer that was placed, in the first free slot.
     */
    fun repeat() {
        if (!atSlots()) return
        val last = player.lastExchangeOffer()
        if (last == null) {
            player.sendMessage(NO_LAST_OFFER)
            return
        }
        refusalToRepeat(last)?.let {
            player.sendMessage(it.message)
            return
        }
        val slot = freeSlot()
        if (slot == null) {
            player.sendMessage(ExchangeRefusal.NO_FREE_SLOT.message)
            return
        }
        var quantity = last.quantity
        if (last.type == OfferType.SELL) {
            quantity = minOf(quantity.toLong(), carried(last.itemId)).toInt()
            if (quantity == 0) {
                player.sendMessage(ExchangeRefusal.NOT_ENOUGH_ITEMS.message)
                return
            }
        }
        ExchangeOfferScreen.repeat(session, slot, last.type, last.itemId, last.price, quantity)
    }

    /**
     * Why a saved offer can't be set up again, or `null`. An item can stop being tradeable after it was placed.
     */
    private fun refusalToRepeat(last: LastOffer): ExchangeRefusal? = when {
        !ItemExchangeDefinition.canTrade(last.itemId) -> ExchangeRefusal.NOT_LISTED
        last.quantity < 1 -> ExchangeRefusal.QUANTITY
        last.price < 1 -> ExchangeRefusal.PRICE
        last.quantity.toLong() * last.price > Int.MAX_VALUE -> ExchangeRefusal.TOO_EXPENSIVE
        else -> null
    }

    /**
     * The offer in a slot that was clicked, if the slot still shows it.
     */
    private fun clicked(slot: Int): ExchangeOffer? {
        if (!atSlots()) return null
        val offer = session.offer(slot)
        if (offer == null || offer.id != shown[slot]?.id) {
            draw()
            return null
        }
        return offer
    }

    /** The first slot without an offer, or `null`. */
    internal fun freeSlot(): Int? = freeSlot(session.offers())

    /** If a button of the slots can be clicked: they are what the window shows, and its session is open. */
    private fun atSlots(): Boolean = session.isOpen && !detail.isShown

    /** How many of an item and of its notes the player carries. */
    internal fun carried(itemId: Int): Long {
        val kinds = setOf(itemId, ItemDefinition.ALL.retrieve(itemId).notedId.orElse(itemId))
        return player.inventory.sumOf { if (it != null && it.id in kinds && !it.isDynamic) it.amount.toLong() else 0L }
    }

    /** Shows a slot as empty or with an offer, and everything about the offer that does not change. */
    private fun show(name: String, offer: Shown?) {
        player.queue(WidgetVisibilityMessageWriter(ImportedWidgets.id("$name.empty"), offer != null))
        player.queue(WidgetVisibilityMessageWriter(ImportedWidgets.id("$name.offer"), offer == null))
        if (offer == null) return
        val item = ItemDefinition.ALL.retrieve(offer.itemId)
        player.sendText(if (offer.type == OfferType.BUY) "Buy" else "Sell", ImportedWidgets.id("$name.type"))
        player.queue(WidgetItemsMessageWriter(ImportedWidgets.id("$name.item"),
            listOf(Item(offer.itemId, offer.quantity))))
        player.sendText(SmallFont.wrap(item.name, NAME_WIDTH), ImportedWidgets.id("$name.item_name"))
        player.sendText(coins(offer.price), ImportedWidgets.id("$name.price"))
    }

    /**
     * The bar and the options of an offer. An open one is orange for the part that has traded. One that has ended is full,
     * green if all of it traded and red if it was aborted, and can only be looked at.
     */
    private fun progress(name: String, offer: Shown) {
        val bar = ProgressBar("$name.bar")
        val options = OptionButton("$name.options")
        when (offer.state) {
            OfferState.OPEN -> {
                bar.show(player, BarColour.ORANGE, offer.filled.toLong(), offer.quantity.toLong())
                options.showAll(player)
            }

            OfferState.FINISHED -> {
                bar.show(player, BarColour.GREEN, 100)
                options.showOnly(player, 1)
            }

            OfferState.ABORTED -> {
                bar.show(player, BarColour.RED, 100)
                options.showOnly(player, 1)
            }
        }
    }

    private fun coins(amount: Int): String =
        NumberFormat.getIntegerInstance(Locale.US).format(amount) + if (amount == 1) " coin" else " coins"

    companion object {

        /** The name of the screen in `imported_widgets.json`. */
        const val SCREEN = "exchange_offers"

        /** The name of the player's items beside it. */
        const val ITEMS = "exchange_items"

        /** The number of slots on the screen. */
        const val SLOTS = 8

        /** How wide the name of an item may be before it goes on in the next line. */
        private const val NAME_WIDTH = 65

        /** The two lines that answer "Abort offer". One line of the chatbox cannot hold both. */
        val ABORTED = listOf("Abort request acknowledged.",
            "Please be aware that your offer may have already been completed.")

        const val NO_LAST_OFFER = "You have no offer to repeat."

        /** The first slot that none of these offers of one account is in, or `null`. */
        internal fun freeSlot(offers: List<ExchangeOffer>): Int? {
            val used = offers.mapTo(HashSet()) { it.slot }
            return (0 until minOf(SLOTS, Luna.settings().exchange().slots())).firstOrNull { it !in used }
        }
    }
}
