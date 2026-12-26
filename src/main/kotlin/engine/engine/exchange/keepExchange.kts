package engine.exchange

import api.bot.action.trading.BotExchangeMerchant
import api.predef.on
import api.predef.world
import engine.bot.dashboard.ExchangeRecorder
import io.luna.game.event.impl.LoginEvent
import io.luna.game.event.impl.LogoutEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

/*
 * @author cbartram
 */

on(ServerLaunchEvent::class) {
    world.exchange?.addSavedListener { ExchangeNews.announce(world, it) }
    world.exchange?.addSavedListener { ExchangePrices.heard(world.economy, it) }
    world.exchange?.addSavedListener { BotExchangeMerchant.heard(world, it) }
    // Registered before the first tick, so that the dashboard misses nothing of the start of the server.
    world.exchange?.addSavedListener { ExchangeRecorder.live.heard(world, it) }
}

// An account that has been away for too long has its offers paused, until it logs in.
on(LoginEvent::class) {
    world.exchange?.let {
        ExchangeNews.report(plr, it)
        it.loggedIn(plr.username)
    }
}

on(LogoutEvent::class) {
    world.exchange?.end(plr.username)
    world.exchange?.loggedOut(plr.username)
}
