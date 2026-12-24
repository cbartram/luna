package engine.exchange

import io.luna.game.model.item.economy.ExchangeFill
import io.luna.game.model.item.economy.WorldEconomy

/**
 * Lets the trades of the Grand Exchange move the guide prices. Offers alone move nothing.
 *
 * Only changes that are on the disk may come here, so that a trade that a crash undoes never moves a price. Trades that
 * wait for the next price update when the server stops are not sampled, and none is sampled twice, because the changes
 * that were saved before a start are not announced again.
 *
 * @author cbartram
 */
internal object ExchangePrices {

    /**
     * For [ExchangeService.addSavedListener]. It only queues, so it costs the game thread next to nothing.
     */
    fun heard(economy: WorldEconomy, event: ExchangeEvent) {
        when (event) {
            is ExchangeEvent.Traded -> {
                val trade = event.trade
                economy.addExchangeTrade(ExchangeFill(trade.itemId, trade.quantity, trade.price,
                    trade.buy.account, trade.sell.account, trade.buy.id, trade.sell.id,
                    trade.buy.state == OfferState.OPEN, trade.sell.state == OfferState.OPEN, trade.time))
            }
            is ExchangeEvent.Aborted -> economy.endExchangeOffer(event.offer.id)
            else -> {}
        }
    }
}
