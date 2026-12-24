package engine.exchange

import io.luna.game.model.EntityState
import io.luna.game.model.World
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.Player
import java.text.NumberFormat
import java.util.Locale

/**
 * What players are told in the chatbox about their offers. All of it is about changes that are on the disk, so that a
 * crash cannot take back what was said.
 *
 * @author cbartram
 */
internal object ExchangeNews {

    /**
     * Tells a player who is online that a trade finished their offer. For [ExchangeService.addSavedListener].
     */
    fun announce(world: World, event: ExchangeEvent) {
        if (event !is ExchangeEvent.Traded) return
        for (offer in listOf(event.trade.buy, event.trade.sell)) {
            if (offer.state != OfferState.FINISHED) continue
            val player = world.playerMap[offer.account] ?: continue
            if (!player.isBot && player.state == EntityState.ACTIVE) player.sendMessage(finished(offer))
        }
    }

    /**
     * Tells a player who has just logged in about the offers that have something waiting. This has to come before
     * [ExchangeService.loggedIn], whose trades are not saved yet and are announced when they are.
     *
     * An offer with a trade that is not on the disk at this moment, which takes about a tick, is left out. If the trade
     * finished it, that is announced once it is saved. A part that was filled is told at the next login.
     */
    fun report(player: Player, exchange: ExchangeService) {
        if (player.isBot) return
        for (offer in exchange.offersOf(player.username).sortedBy { it.slot }) {
            if (!exchange.isSaved(offer.id)) continue
            if (offer.state == OfferState.FINISHED) {
                player.sendMessage(finished(offer))
            } else if (offer.state == OfferState.OPEN && (offer.readyItems > 0 || offer.readyCoins > 0)) {
                val done = if (offer.type == OfferType.BUY) "Bought" else "Sold"
                player.sendMessage("Grand Exchange: $done ${number(offer.filled)}/${number(offer.quantity)} x " +
                    "${name(offer)}.")
            }
        }
    }

    private fun finished(offer: ExchangeOffer): String {
        val done = if (offer.type == OfferType.BUY) "buying" else "selling"
        return "Grand Exchange: Finished $done ${number(offer.quantity)} x ${name(offer)}."
    }

    private fun number(value: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(value)

    private fun name(offer: ExchangeOffer): String = ItemDefinition.ALL.retrieve(offer.itemId).name
}
