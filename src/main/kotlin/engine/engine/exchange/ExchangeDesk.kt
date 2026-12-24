package engine.exchange

import api.predef.*
import io.luna.game.model.mob.Player

/**
 * Answers the clicks that lead to the Grand Exchange: "Exchange" and "History" on a clerk, "Exchange" on the booth in
 * front of one, and "Collect" on a banker, bank booth or bank chest. Each gives a short message while the exchange has
 * no screens, and the screens open from here.
 *
 * A clerk says it in a dialogue. A booth has nobody to say it, so it goes to the chatbox.
 *
 * @author cbartram
 */
object ExchangeDesk {

    /**
     * What a click on the exchange answers.
     */
    const val NOT_OPEN = "The Grand Exchange is not open yet."

    /**
     * Opens the offers, asked from the [clerk] with this NPC number, or from a booth.
     */
    fun exchange(plr: Player, clerk: Int? = null) = answer(plr, clerk)

    /**
     * Opens the trade history, asked from the [clerk] with this NPC number.
     */
    fun history(plr: Player, clerk: Int? = null) = answer(plr, clerk)

    /**
     * Opens the collection box.
     */
    fun collect(plr: Player) = plr.sendMessage(NOT_OPEN)

    private fun answer(plr: Player, clerk: Int?) {
        if (clerk == null) {
            plr.sendMessage(NOT_OPEN)
        } else {
            plr.newDialogue().npc(clerk, NOT_OPEN).open()
        }
    }
}
