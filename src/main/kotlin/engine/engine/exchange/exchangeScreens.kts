package engine.exchange

import api.predef.*
import api.widget.OptionButton
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedWidgets

/*
 * The buttons of the Grand Exchange screens. A click that arrives while the screen is not open does nothing.
 *
 * @author cbartram
 */

/** Registers [action] for a button of the offer slots. */
fun slotsButton(id: Int, action: ExchangeOffersInterface.() -> Unit) {
    button(id) { plr.overlays.getOverlay(ExchangeOffersInterface::class.java)?.action() }
}

// The published cache may not have the screen yet.
if (ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN)) {
    val screen = ExchangeOffersInterface.SCREEN
    slotsButton(ImportedWidgets.id("$screen.history")) { ExchangeDesk.history(session.player) }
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
}
