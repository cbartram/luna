package engine.exchange

import api.predef.*
import api.predef.ext.*
import io.luna.game.model.EntityState
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.def.ItemExchangeDefinition
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.overlay.StandardInterface
import io.luna.game.task.Task
import io.luna.net.msg.out.WidgetItemsMessageWriter
import io.luna.net.msg.out.WidgetPositionMessageWriter
import io.luna.net.msg.out.WidgetScrollMessageWriter
import io.luna.util.parser.impl.ImportedWidgets
import java.text.NumberFormat
import java.util.Locale

/**
 * The trade history of the Grand Exchange: the last 40 offers of an account that finished, or were aborted after a part
 * had traded, the newest first. "Exchange" leads back to the offer slots, and "Buy-offer" on the picture of a row sets
 * up a buy offer with the item, the quantity and the price for each of that row. "Examine" is the one that the client
 * has for every item that it shows. It is the screen `exchange_history` of `data/tools/interfaces/screens.py`, so it can
 * only be opened with a cache that has it, see [ExchangeDesk.history].
 *
 * The rows are those of the moment that it was opened, so that a click means the row that the client shows. It collects
 * and places nothing, so it has no session and needs no Bank PIN. It closes once its owner is no longer where they opened
 * it.
 *
 * A bot's click does not pass through the check that a player's click does, so every click looks at the screen, the row
 * and where its owner stands by itself.
 *
 * @author cbartram
 */
class ExchangeHistoryInterface(private val player: Player) : StandardInterface(ImportedWidgets.id(SCREEN)) {

    /** What a row shows: what traded, the coins that the owner paid or got, and the tax that was taken from them. */
    private data class Row(val type: OfferType, val itemId: Int, val quantity: Int, val coins: Long, val tax: Long) {

        /** What one of them cost, before tax. */
        val each: Long
            get() = (coins + tax) / quantity
    }

    private val position = player.position

    private var rows = emptyList<Row>()

    private var watcher: Task? = null

    /** If the owner is still where they opened it, and able to click. */
    private val isInReach: Boolean
        get() = player.state == EntityState.ACTIVE && player.health > 0 && player.position == position

    override fun open(player: Player) {
        super.open(player)
        val history = player.world.exchange?.history(player.username).orEmpty()
        rows = history.take(ROWS).map { it.offer }
            .map { Row(it.type, it.itemId, it.filled, it.coins, it.tax) }
        draw()
        watcher = object : Task(false, 1) {
            override fun execute() {
                when {
                    !isOpen -> cancel()
                    !isInReach -> player.overlays.closeWindows(false)
                }
            }
        }.also { player.world.schedule(it) }
    }

    override fun onClose(player: Player) {
        watcher?.cancel()
    }

    /**
     * "Exchange": back to the offer slots.
     */
    fun exchange() {
        if (!canClick()) return
        ExchangeDesk.exchange(player)
    }

    /**
     * "Buy-offer" on the picture of a row, counted from 0: sets up a buy offer in the first free slot.
     */
    fun buy(index: Int, itemId: Int) {
        if (!canClick()) return
        val row = rows.getOrNull(index)?.takeIf { it.itemId == itemId } ?: return
        val exchange = player.world.exchange ?: return
        val refusal = when {
            !ItemExchangeDefinition.canTrade(row.itemId) -> ExchangeRefusal.NOT_LISTED
            row.each > Int.MAX_VALUE / row.quantity -> ExchangeRefusal.TOO_EXPENSIVE
            ExchangeOffersInterface.freeSlot(exchange.offersOf(player.username)) == null ->
                ExchangeRefusal.NO_FREE_SLOT

            else -> null
        }
        if (refusal != null) {
            player.sendMessage(refusal.message)
            return
        }
        if (!ExchangeDesk.open(player)) {
            player.sendMessage(ExchangeDesk.NOT_OPEN)
            return
        }
        val session = player.overlays.getOverlay(ExchangeOffersInterface::class.java)?.session ?: return
        val slot = ExchangeOffersInterface.freeSlot(session.offers()) ?: return
        ExchangeOfferScreen.repeat(session, slot, OfferType.BUY, row.itemId, row.each.toInt(), row.quantity)
    }

    /** If a click counts: the history is on the screen, and its owner has not left. */
    private fun canClick(): Boolean {
        if (!isOpen) return false
        if (isInReach) return true
        player.overlays.closeWindows(false)
        return false
    }

    /** Sends the whole screen, since the client keeps what an earlier time that it was open has left. */
    private fun draw() {
        player.sendText(if (rows.isEmpty()) NO_TRADES else "", ImportedWidgets.id("$SCREEN.empty"))
        player.queue(WidgetScrollMessageWriter(ImportedWidgets.id("$SCREEN.list"), 0))
        // The background of the rows is moved up past the top of the list by the rows that have no trade.
        move("rows", 0, (rows.size - ROWS) * ROW_HEIGHT)
        player.queue(WidgetItemsMessageWriter(ImportedWidgets.id("$SCREEN.items"),
            Array(ROWS) { rows.getOrNull(it)?.let { row -> Item(row.itemId, row.quantity) } }))
        for (index in 0 until ROWS) show("row${index + 1}", rows.getOrNull(index))
    }

    /** Sends one row, or takes everything out of it. */
    private fun show(name: String, row: Row?) {
        move("$name.buy_bag", if (row?.type == OfferType.BUY) 0 else OUT_OF_SIGHT, 0)
        move("$name.sell_bag", if (row?.type == OfferType.SELL) 0 else OUT_OF_SIGHT, 0)
        val type = when (row?.type) {
            OfferType.BUY -> "Bought:"
            OfferType.SELL -> "Sold:"
            null -> ""
        }
        text("$name.type", type)
        lines("$name.name", row?.let { nameLines(it.itemId, it.quantity) }.orEmpty(), NAME_LINES)
        lines("$name.coins", row?.let { coinLines(it.quantity, it.coins, it.tax) }.orEmpty(), COIN_LINES)
    }

    /**
     * Sends a text, moved down by half a line for each line that it has less than [most], which keeps it in the middle of
     * its row.
     */
    private fun lines(name: String, lines: List<String>, most: Int) {
        move(name, 0, if (lines.isEmpty()) 0 else (most - lines.size) * LINE_HEIGHT / 2)
        // The client starts a new line at a backslash and an `n`.
        text(name, lines.joinToString("\\n"))
    }

    private fun text(name: String, text: String) = player.sendText(text, ImportedWidgets.id("$SCREEN.$name"))

    private fun move(name: String, x: Int, y: Int) =
        player.queue(WidgetPositionMessageWriter(ImportedWidgets.id("$SCREEN.$name"), x, y))

    companion object {

        /** The name of the screen in `imported_widgets.json`. */
        const val SCREEN = "exchange_history"

        /** The number of rows, `HISTORY_ROWS` of `screens.py`. */
        const val ROWS = 40

        /** The height of a row, `HISTORY_ROW` of `screens.py`. */
        const val ROW_HEIGHT = 46

        /** How wide the column of the names and the one of the coins are. */
        const val NAME_WIDTH = 120
        const val COINS_WIDTH = 188

        /** What it says without any trade. */
        const val NO_TRADES = "You have no recorded Grand Exchange trades."

        /** How far a bag that is not shown is moved, which takes it out of the list. */
        private const val OUT_OF_SIGHT = -500

        /** How high a line of the small font is, and how many lines a name and the coins have their places for. */
        private const val LINE_HEIGHT = 12
        private const val NAME_LINES = 2
        private const val COIN_LINES = 3

        /** The tag that gives the rest of a line the colour of a value. */
        private const val VALUE = "@or1@"

        /** The name of an item, and how many below it if it was more than one. */
        fun nameLines(itemId: Int, quantity: Int): List<String> {
            val name = SmallFont.wrap(ItemDefinition.ALL.retrieve(itemId).name, NAME_WIDTH).split("\\n")
                .map { VALUE + it }
            return if (quantity > 1) name + "x ${number(quantity.toLong())}" else name
        }

        /**
         * The coins of a row, then for a taxed sale in the colour of the widget the price and the tax that was taken from
         * it, and the price for each if it was more than one.
         */
        fun coinLines(quantity: Int, coins: Long, tax: Long): List<String> {
            val lines = arrayListOf(VALUE + number(coins) + if (coins == 1L) " coin" else " coins")
            if (tax > 0) lines += "(${number(coins + tax)} - ${number(tax)})"
            if (quantity > 1) lines += "$VALUE= ${number((coins + tax) / quantity)} each"
            return lines
        }

        private fun number(amount: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(amount)
    }
}
