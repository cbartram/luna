package engine.exchange

import api.predef.*
import game.content.bankPin.PinEntryInterface
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedWidgets

/**
 * Answers the clicks that lead to the Grand Exchange: "Exchange" and "History" on a clerk, "Exchange" on the booth in
 * front of one, and "Collect" on a banker, bank booth or bank chest. The screens open from here.
 *
 * The exchange is open while `exchange.enabled` is on and the cache has its screens. Otherwise every click says that it is
 * not. The history and the collection box have no screen yet and say so.
 *
 * A clerk says it in a dialogue. A booth has nobody to say it, so it goes to the chatbox.
 *
 * @author cbartram
 */
object ExchangeDesk {

    /**
     * What a click on the exchange answers while it is closed.
     */
    const val NOT_OPEN = "The Grand Exchange is not open yet."

    /**
     * If the offers can be opened for this player.
     */
    fun isAvailable(plr: Player): Boolean =
        plr.world?.exchange?.isEnabled == true && ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) &&
            ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS)

    /**
     * Opens the offers, asked from the [clerk] with this NPC number, or from a booth.
     */
    fun exchange(plr: Player, clerk: Int? = null) {
        if (!open(plr)) answer(plr, clerk, NOT_OPEN)
    }

    /**
     * Opens the eight offer slots in a new session, if the exchange is open.
     */
    fun open(plr: Player): Boolean {
        if (!isAvailable(plr)) return false
        val session = plr.world.exchange!!.open(plr)
        plr.overlays.open(ExchangeOffersInterface(session))
        return true
    }

    /**
     * Opens the trade history, asked from the [clerk] with this NPC number.
     */
    fun history(plr: Player, clerk: Int? = null) = answer(plr, clerk, noScreenYet(plr))

    /**
     * Opens the collection box.
     */
    fun collect(plr: Player) = plr.sendMessage(noScreenYet(plr))

    /**
     * Goes on with [then] once the player has entered their Bank PIN on the keypad that is open. Without a keypad it
     * does nothing. Buying and collecting open the keypad over the window that they were asked from, which ends its
     * session, so [then] opens that window again.
     */
    fun afterPin(plr: Player, then: (Player) -> Unit) {
        plr.overlays.getOverlay(PinEntryInterface::class.java)?.then = then
    }

    /** What a click answers that has no screen. */
    private fun noScreenYet(plr: Player) = if (isAvailable(plr)) ExchangeOfferScreen.NOT_READY else NOT_OPEN

    private fun answer(plr: Player, clerk: Int?, text: String) {
        if (clerk == null) {
            plr.sendMessage(text)
        } else {
            plr.newDialogue().npc(clerk, text).open()
        }
    }
}
