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
 * not. A player who still has offers keeps the screens while the setting is off, to abort them and to collect what is
 * theirs, and the exchange refuses every new offer. The collection box needs only its own screen. The history needs its
 * screen as well as those of the offers, and with a cache that lacks it says that it is not open.
 *
 * A player whose client has an older cache cannot draw the screens, so nothing is opened and they are told to update.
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
     * What a click answers a player whose client is too old to draw the screen.
     */
    const val OLD_CLIENT = "Please update your game client to use the Grand Exchange."

    /**
     * What a banker is asked for the collection box.
     */
    const val COLLECT_OPTION = "I'd like to collect items from the Grand Exchange."

    /**
     * If the offers can be opened for this player.
     */
    fun isAvailable(plr: Player): Boolean =
        serves(plr) && ImportedWidgets.isInCache(ExchangeOffersInterface.SCREEN) &&
            ImportedWidgets.isInCache(ExchangeOffersInterface.ITEMS)

    /**
     * Opens the offers, asked from the [clerk] with this NPC number, or from a booth.
     */
    fun exchange(plr: Player, clerk: Int? = null) {
        if (!open(plr)) answer(plr, clerk, if (isAvailable(plr)) OLD_CLIENT else NOT_OPEN)
    }

    /**
     * Opens the eight offer slots in a new session, if the exchange is open.
     */
    fun open(plr: Player): Boolean {
        if (!isAvailable(plr) || !canDraw(plr, ExchangeOffersInterface.SCREEN, ExchangeOffersInterface.ITEMS)) {
            return false
        }
        val session = plr.world.exchange!!.open(plr)
        plr.overlays.open(ExchangeOffersInterface(session))
        return true
    }

    /**
     * Opens the trade history, asked from the [clerk] with this NPC number, or from the button of the offer slots.
     */
    fun history(plr: Player, clerk: Int? = null) {
        when {
            !isAvailable(plr) -> answer(plr, clerk, NOT_OPEN)
            !canDraw(plr, ExchangeOffersInterface.SCREEN, ExchangeOffersInterface.ITEMS) ->
                answer(plr, clerk, OLD_CLIENT)

            !ImportedWidgets.isInCache(ExchangeHistoryInterface.SCREEN) ->
                answer(plr, clerk, ExchangeOfferScreen.NOT_READY)

            !canDraw(plr, ExchangeHistoryInterface.SCREEN) -> answer(plr, clerk, OLD_CLIENT)

            else -> plr.overlays.open(ExchangeHistoryInterface(plr))
        }
    }

    /**
     * If the collection box can be opened for this player.
     */
    fun hasCollectionBox(plr: Player): Boolean =
        serves(plr) && ImportedWidgets.isInCache(CollectionBoxInterface.SCREEN)

    /**
     * Opens the collection box in a new session that only collects. An account with a Bank PIN that has not been entered
     * gets the keypad first, and the box once the PIN is right.
     */
    fun collect(plr: Player) {
        if (!hasCollectionBox(plr)) {
            plr.sendMessage(NOT_OPEN)
            return
        }
        if (!canDraw(plr, CollectionBoxInterface.SCREEN)) {
            plr.sendMessage(OLD_CLIENT)
            return
        }
        if (!plr.bank.passesOpenCheck()) {
            afterPin(plr, ::collect)
            return
        }
        val session = plr.world.exchange!!.open(plr, collectOnly = true)
        plr.overlays.open(CollectionBoxInterface(session))
    }

    /**
     * The player says [COLLECT_OPTION] to a banker, and gets the collection box.
     */
    fun collectDialogue(plr: Player) {
        plr.newDialogue()
            .player(COLLECT_OPTION)
            .then { collect(it) }
            .open()
    }

    /**
     * Goes on with [then] once the player has entered their Bank PIN on the keypad that is open. Without a keypad it
     * does nothing. Buying and collecting open the keypad over the window that they were asked from, which ends its
     * session, so [then] opens that window again.
     */
    fun afterPin(plr: Player, then: (Player) -> Unit) {
        plr.overlays.getOverlay(PinEntryInterface::class.java)?.then = then
    }

    /** If there is an exchange for this player: one that takes new offers, or one that still holds offers of theirs. */
    private fun serves(plr: Player): Boolean {
        val service = plr.world?.exchange ?: return false
        return service.isEnabled || service.offersOf(plr.username).isNotEmpty()
    }

    private fun canDraw(plr: Player, vararg screens: String) =
        screens.none { plr.lacksWidgets(ImportedWidgets.countFor(it)) }

    private fun answer(plr: Player, clerk: Int?, text: String) {
        if (clerk == null) {
            plr.sendMessage(text)
        } else {
            plr.newDialogue().npc(clerk, text).open()
        }
    }
}
