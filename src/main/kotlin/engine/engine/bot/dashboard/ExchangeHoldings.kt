package engine.bot.dashboard

import engine.exchange.ExchangeOffer
import io.luna.game.model.World

/**
 * What the offers of an account hold on the Grand Exchange, what waits to be collected included. These coins and items
 * are in no inventory and no bank, so they count in wealth beside what the account has there.
 *
 * @property coins The coins.
 * @property goods What the items are worth.
 * @author cbartram
 */
internal data class Holdings(val coins: Long, val goods: Long) {

    /** Everything together. */
    val worth: Long
        get() = coins + goods

    companion object {
        val NOTHING = Holdings(0, 0)

        /**
         * @param priceOf Finds what an item is worth. It must not change the economy.
         */
        fun of(offers: Iterable<ExchangeOffer>, priceOf: (Int) -> Long): Holdings {
            var coins = 0L
            var goods = 0L
            for (offer in offers) {
                coins += offer.heldCoins + offer.readyCoins
                val items = offer.heldItems.toLong() + offer.readyItems
                if (items > 0) goods += items * priceOf(offer.itemId)
            }
            return if (coins == 0L && goods == 0L) NOTHING else Holdings(coins, goods)
        }

        /**
         * What the offers of one account hold now. Game thread only.
         */
        fun of(world: World, account: String): Holdings {
            val exchange = world.exchange ?: return NOTHING
            return of(exchange.offersOf(account)) { world.economy.peekPrice(it) }
        }
    }
}
