package engine.exchange

/**
 * Where the eight offer slots lead: setting up an offer and looking at one, which the same window shows in place of the
 * slots, see [ExchangeOfferDetail].
 *
 * Each is called while the slots are on the screen, with the [ExchangeSession] of that screen, which is open and whose
 * `player` clicked. Without that screen each does nothing. Slots are numbered from 0.
 *
 * @author cbartram
 */
object ExchangeOfferScreen {

    /**
     * What a click answers that has no screen yet.
     */
    const val NOT_READY = "This is not open yet."

    /**
     * Begins an offer in an empty slot, from its buy or sell bag.
     */
    fun setUp(session: ExchangeSession, slot: Int, type: OfferType) {
        detail(session)?.setUp(slot, type)
    }

    /**
     * Shows the offer in a slot, from "View offer".
     */
    fun view(session: ExchangeSession, slot: Int) {
        detail(session)?.view(slot)
    }

    /**
     * Sets up the last offer again in a free slot, from "Repeat Offer". For a sale, [quantity] is never more than the
     * player still carries.
     */
    fun repeat(session: ExchangeSession, slot: Int, type: OfferType, itemId: Int, price: Int, quantity: Int) {
        detail(session)?.fill(slot, type, itemId, price, quantity)
    }

    private fun detail(session: ExchangeSession): ExchangeOfferDetail? =
        session.player.overlays.getOverlay(ExchangeOffersInterface::class.java)
            ?.takeIf { it.session === session }?.detail
}
