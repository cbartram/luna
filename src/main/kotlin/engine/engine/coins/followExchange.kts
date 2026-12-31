package engine.coins

import api.predef.on
import api.predef.world
import engine.bot.dashboard.botName
import engine.exchange.ExchangeEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

/*
 * @author cbartram
 */

on(ServerLaunchEvent::class) {
    val exchange = world.exchange ?: return@on
    CoinLedger.live.startingWith(offerCoins(exchange.offers()))
    exchange.addSavedListener { event ->
        if (event is ExchangeEvent.Traded) {
            val trade = event.trade
            CoinLedger.live.filled(
                trade.buy.account, botName(world, trade.buy.account) != null,
                trade.sell.account, botName(world, trade.sell.account) != null,
                trade.price.toLong() * trade.quantity, trade.tax)
        }
    }
}
