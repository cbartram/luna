package engine.exchange

import api.predef.ext.*
import api.widget.BarColour
import api.widget.OptionButton
import api.widget.ProgressBar
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.StandardInterface
import io.luna.game.task.Task
import io.luna.net.msg.out.WidgetItemsMessageWriter
import io.luna.net.msg.out.WidgetVisibilityMessageWriter
import io.luna.util.parser.impl.ImportedWidgets

/**
 * The collection box, which every bank opens: the eight offer slots with their progress and what is ready of each, items
 * on the left and coins on the right. "Examine" is the one that the client has for every item that it shows. It is the
 * screen `collection_box` of `data/tools/interfaces/screens.py`, so it can only be opened with a cache that has it, see
 * [ExchangeDesk.collect]. Its [session] collects only.
 *
 * Opening it sends every box. After that it looks at the offers on every tick and sends what changed. Closing it, or
 * opening another window over it, ends the session.
 *
 * A bot's click does not pass through the check that a player's click does, and an offer can change between two ticks, so
 * every click looks at the offer itself. A click on a box whose offer is not the one that was shown only updates the
 * screen.
 *
 * @author cbartram
 */
class CollectionBoxInterface(val session: ExchangeSession) : StandardInterface(ImportedWidgets.id(SCREEN)) {

    /** What a box shows of its offer. */
    private data class Shown(val id: Long, val type: OfferType, val itemId: Int, val quantity: Int, val filled: Int,
                             val state: OfferState, val items: Int, val coins: Int, val saved: Boolean)

    /** What the client has of each box, by its slot from 0. `null` is an empty box. */
    private val shown = arrayOfNulls<Shown>(SLOTS)

    private val player: Player
        get() = session.player

    private var watcher: Task? = null

    override fun open(player: Player) {
        super.open(player)
        draw(all = true)
        watcher = object : Task(false, 1) {
            override fun execute() {
                when {
                    !isOpen -> cancel()
                    !session.isOpen -> player.overlays.closeWindows(false)
                    else -> draw()
                }
            }
        }.also { player.world.schedule(it) }
    }

    override fun onClose(player: Player) {
        watcher?.cancel()
        session.close()
    }

    /**
     * Sends the boxes that are not as the client has them.
     *
     * @param all Sends every box, since the client and the server remember different things about an earlier time that
     * the screen was open.
     */
    fun draw(all: Boolean = false) {
        if (!isOpen) return
        val offers = session.offers().associateBy { it.slot }
        for (slot in 0 until SLOTS) {
            val offer = offers[slot]
            val now = offer?.let {
                Shown(it.id, it.type, it.itemId, it.quantity, it.filled, it.state, it.readyItems,
                    it.readyCoins.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), session.isSaved(it.id))
            }
            if (!all && now == shown[slot]) continue
            shown[slot] = now
            show("$SCREEN.box${slot + 1}", now)
        }
    }

    /**
     * "Collect to inventory" and "Collect to bank", for every box.
     */
    fun collectAll(toBank: Boolean) {
        if (!session.isOpen) return
        finish(session.collectAll(toBank))
    }

    /**
     * "Collect", "Collect-notes", "Collect-items" and "Bank" on one of the two item boxes of a box. While the last change
     * of the offer is not on the disk yet, they have no options, and nothing happens.
     *
     * @param items The box of the items, or else the one of the coins.
     * @param toBank Into the bank instead of the inventory.
     * @param asItems Keeps items as items instead of notes.
     */
    fun collect(slot: Int, items: Boolean, toBank: Boolean, asItems: Boolean = false) {
        val offer = clicked(slot) ?: return
        if (!session.isSaved(offer.id)) return draw()
        finish(listOf(session.collect(slot, toBank, asItems, items, !items)))
    }

    /** The offer of a box that was clicked, if the box still shows it. */
    private fun clicked(slot: Int): ExchangeOffer? {
        if (!session.isOpen) return null
        val offer = session.offer(slot)
        if (offer == null || offer.id != shown[slot]?.id) {
            draw()
            return null
        }
        return offer
    }

    /** Asks for the Bank PIN if that is why something was refused, and otherwise shows what has changed. */
    private fun finish(results: List<ExchangeResult>) {
        if (results.any { it is ExchangeResult.Refused && it.reason == ExchangeRefusal.BANK_PIN }) {
            ExchangeDesk.afterPin(player) { ExchangeDesk.collect(it) }
        }
        draw()
    }

    /** Sends all of one box. */
    private fun show(name: String, offer: Shown?) {
        visible("$name.offer", offer != null)
        if (offer == null) return
        visible("$name.buy", offer.type == OfferType.BUY)
        visible("$name.sell", offer.type == OfferType.SELL)
        items("$name.item", Item(offer.itemId, offer.quantity))
        val bar = ProgressBar("$name.bar", BAR)
        when (offer.state) {
            OfferState.OPEN -> bar.show(player, BarColour.ORANGE, offer.filled.toLong(), offer.quantity.toLong())
            OfferState.FINISHED -> bar.show(player, BarColour.GREEN, 100)
            OfferState.ABORTED -> bar.show(player, BarColour.RED, 100)
        }
        items("$name.items", if (offer.items > 0) Item(offer.itemId, offer.items) else null)
        items("$name.coins", if (offer.coins > 0) Item(ExchangeTransfers.COINS, offer.coins) else null)
        val waiting = !offer.saved && (offer.items > 0 || offer.coins > 0)
        player.sendText(if (waiting) ExchangeOfferDetail.WAITING else "", ImportedWidgets.id("$name.waiting"))

        val itemOptions = OptionButton("$name.items_options")
        val definition = ItemDefinition.ALL.retrieve(offer.itemId)
        when {
            waiting || offer.items == 0 -> itemOptions.showOnly(player)
            offer.items > 1 && !definition.isStackable && definition.notedId.isPresent ->
                itemOptions.showOnly(player, NOTES, ITEMS, BANK)

            else -> itemOptions.showOnly(player, PLAIN, BANK)
        }
        val coinOptions = OptionButton("$name.coins_options")
        if (waiting || offer.coins == 0) coinOptions.showOnly(player) else coinOptions.showAll(player)
    }

    private fun visible(name: String, shown: Boolean) =
        player.queue(WidgetVisibilityMessageWriter(ImportedWidgets.id(name), !shown))

    private fun items(name: String, item: Item?) =
        player.queue(WidgetItemsMessageWriter(ImportedWidgets.id(name), arrayOf(item)))

    companion object {

        /** The name of the screen in `imported_widgets.json`. */
        const val SCREEN = "collection_box"

        /** The number of boxes on the screen. */
        const val SLOTS = ExchangeOffersInterface.SLOTS

        /** The width of the inside of the progress bar of a box, `BOX_BAR` of `screens.py`. */
        const val BAR = 38

        /** The options of the box of the items, by their place in `screens.py`. */
        const val NOTES = 1
        const val ITEMS = 2
        const val PLAIN = 3
        const val BANK = 4

        /** The options of the box of the coins. */
        const val COINS_COLLECT = 1
        const val COINS_BANK = 2
    }
}
