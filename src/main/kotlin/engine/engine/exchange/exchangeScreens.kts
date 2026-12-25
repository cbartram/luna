package engine.exchange

import api.predef.*
import api.widget.OptionButton
import io.luna.game.event.impl.WidgetItemClickEvent.WidgetItemFirstClickEvent
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedWidgets

/*
 * The buttons of the Grand Exchange screens, of the trade history and of the collection box. A click that arrives while
 * its screen is not open does nothing.
 *
 * @author cbartram
 */

/** Registers [action] for a button of the offer slots. */
fun slotsButton(id: Int, action: ExchangeOffersInterface.() -> Unit) {
    button(id) { plr.overlays.getOverlay(ExchangeOffersInterface::class.java)?.action() }
}

/** Registers [action] for a button of the layer that shows one offer. */
fun detailButton(name: String, action: ExchangeOfferDetail.() -> Unit) {
    slotsButton(ImportedWidgets.id("${ExchangeOffersInterface.SCREEN}.detail.$name")) {
        detail.dropQuestion()
        detail.action()
    }
}

/** Registers [action] for an option of a button of that layer. */
fun detailOption(name: String, option: Int, action: ExchangeOfferDetail.() -> Unit) {
    slotsButton(OptionButton("${ExchangeOffersInterface.SCREEN}.detail.$name").id(option)) {
        detail.dropQuestion()
        detail.action()
    }
}

/** Registers [action] for a button of the collection box. */
fun boxButton(id: Int, action: CollectionBoxInterface.() -> Unit) {
    button(id) { plr.overlays.getOverlay(CollectionBoxInterface::class.java)?.action() }
}

// The published cache may not have the screens yet.
if (ImportedWidgets.isInCache(CollectionBoxInterface.SCREEN)) {
    val box = CollectionBoxInterface.SCREEN
    boxButton(ImportedWidgets.id("$box.inventory")) { collectAll(toBank = false) }
    boxButton(ImportedWidgets.id("$box.bank")) { collectAll(toBank = true) }
    for (slot in 0 until CollectionBoxInterface.SLOTS) {
        val items = OptionButton("$box.box${slot + 1}.items_options")
        boxButton(items.id(CollectionBoxInterface.NOTES)) { collect(slot, items = true, toBank = false) }
        boxButton(items.id(CollectionBoxInterface.ITEMS)) {
            collect(slot, items = true, toBank = false, asItems = true)
        }
        boxButton(items.id(CollectionBoxInterface.PLAIN)) { collect(slot, items = true, toBank = false) }
        boxButton(items.id(CollectionBoxInterface.BANK)) { collect(slot, items = true, toBank = true) }
        val coins = OptionButton("$box.box${slot + 1}.coins_options")
        boxButton(coins.id(CollectionBoxInterface.COINS_COLLECT)) { collect(slot, items = false, toBank = false) }
        boxButton(coins.id(CollectionBoxInterface.COINS_BANK)) { collect(slot, items = false, toBank = true) }
    }
}

if (ImportedWidgets.isInCache(ExchangeHistoryInterface.SCREEN)) {
    button(ImportedWidgets.id("${ExchangeHistoryInterface.SCREEN}.exchange")) {
        plr.overlays.getOverlay(ExchangeHistoryInterface::class.java)?.exchange()
    }

    val rows = ImportedWidgets.id("${ExchangeHistoryInterface.SCREEN}.items")
    on(WidgetItemFirstClickEvent::class)
        .filter { widgetId == rows }
        .then { plr.overlays.getOverlay(ExchangeHistoryInterface::class.java)?.buy(index, itemId) }
}

if (ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) &&
    ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS)
) {
    val screen = ExchangeOffersInterface.SCREEN
    slotsButton(ImportedWidgets.id("$screen.history")) { history() }
    slotsButton(ImportedWidgets.id("$screen.repeat")) { repeat() }
    val collect = OptionButton("$screen.collect_options")
    slotsButton(collect.id(1)) { collect(toBank = false) }
    slotsButton(collect.id(2)) { collect(toBank = true) }
    for (slot in 0 until ExchangeOffersInterface.SLOTS) {
        val name = "$screen.slot${slot + 1}"
        slotsButton(ImportedWidgets.id("$name.buy")) { create(slot, OfferType.BUY) }
        slotsButton(ImportedWidgets.id("$name.sell")) { create(slot, OfferType.SELL) }
        val options = OptionButton("$name.options")
        slotsButton(options.id(1)) { view(slot) }
        slotsButton(options.id(2)) { abort(slot) }
    }

    detailButton("back") { back() }
    detailButton("choose.choose") { chooseItem() }
    detailButton("setup.quantity_minus") { addQuantity(-1) }
    detailButton("setup.quantity_plus") { addQuantity(1) }
    detailButton("setup.quantity_1") { addQuantity(1) }
    detailButton("setup.quantity_10") { addQuantity(10) }
    detailButton("setup.quantity_100") { addQuantity(100) }
    detailButton("setup.quantity_more") { addThousandOrAll() }
    detailButton("setup.quantity_type") { enterQuantity() }
    detailButton("setup.price_minus") { addPrice(-1) }
    detailButton("setup.price_plus") { addPrice(1) }
    detailButton("setup.price_down") { addPercent(-5) }
    detailButton("setup.price_up") { addPercent(5) }
    detailButton("setup.price_guide") { guidePrice() }
    detailButton("setup.price_type") { enterPrice() }
    for ((name, raise) in listOf("setup.price_own_down_options" to false, "setup.price_own_up_options" to true)) {
        detailOption(name, 1) { ownPercent(raise) }
        detailOption(name, 2) { customisePercent(raise) }
    }
    detailButton("confirm.confirm") { confirm() }
    detailButton("warning.yes") { answerWarning(sell = true) }
    detailButton("warning.no") { answerWarning(sell = false) }
    detailButton("status.abort") { abort() }
    detailOption("status.items_options", 1) { collect(items = true, toBank = false) }
    detailOption("status.items_options", 2) { collect(items = true, toBank = false, asItems = true) }
    detailOption("status.items_options", 3) { collect(items = true, toBank = true) }
    detailOption("status.coins_options", 1) { collect(items = false, toBank = false) }
    detailOption("status.coins_options", 2) { collect(items = false, toBank = true) }

    val items = ImportedWidgets.id("${ExchangeOffersInterface.ITEMS}.items")
    on(WidgetItemFirstClickEvent::class)
        .filter { widgetId == items }
        .then {
            plr.overlays.getOverlay(ExchangeOffersInterface::class.java)?.detail?.let {
                it.dropQuestion()
                it.offerItem(index, itemId)
            }
        }
}
