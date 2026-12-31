package engine.bot.economy

import api.predef.on
import api.predef.world
import engine.exchange.ExchangeEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import java.util.concurrent.CompletableFuture

/*
 * @author cbartram
 */

on(ServerLaunchEvent::class) {
    CompletableFuture.runAsync { ItemSales.load() }
    world.exchange?.addSavedListener { event ->
        if (event is ExchangeEvent.Traded) ItemSales.sold(event.trade.itemId, event.trade.time)
    }
}
