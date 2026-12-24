package engine.exchange

import api.predef.on
import api.predef.world
import io.luna.game.event.impl.LoginEvent
import io.luna.game.event.impl.LogoutEvent
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

/*
 * @author cbartram
 */

on(ServerLaunchEvent::class) {
    world.exchange?.addSavedListener { ExchangeNews.announce(world, it) }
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
