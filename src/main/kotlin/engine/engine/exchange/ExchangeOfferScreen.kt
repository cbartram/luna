package engine.exchange

/**
 * Where the eight offer slots lead: setting up an offer and looking at one. There is no screen for either yet, so each
 * only says so.
 *
 * Each is called while the slots are on the screen, with the [ExchangeSession] of that screen, which is open and whose
 * `player` clicked. Slots are numbered from 0.
 *
 * @author cbartram
 */
object ExchangeOfferScreen {

    /**
     * What a click that leads here answers.
     */
    const val NOT_READY = "This is not open yet."

    /**
     * Begins an offer in an empty slot, from its buy or sell bag.
     */
    fun setUp(session: ExchangeSession, slot: Int, type: OfferType) {
        session.player.sendMessage(NOT_READY)
    }

    /**
     * Shows the offer in a slot, from "View offer".
     */
    fun view(session: ExchangeSession, slot: Int, type: OfferType) {
        session.player.sendMessage(NOT_READY)
    }

    /**
     * Sets up the last offer again in a free slot, from "Repeat Offer". For a sale, [quantity] is never more than the
     * player still carries.
     */
    fun repeat(session: ExchangeSession, slot: Int, type: OfferType, itemId: Int, price: Int, quantity: Int) {
        session.player.sendMessage(NOT_READY)
    }
}
