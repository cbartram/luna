package engine.exchange

import api.predef.on
import api.predef.world
import io.luna.game.event.impl.LoginEvent
import io.luna.game.event.impl.LogoutEvent

/*
 * @author cbartram
 */

// An account that has been away for too long has its offers paused, until it logs in.
on(LoginEvent::class) {
    world.exchange?.loggedIn(plr.username)
}

on(LogoutEvent::class) {
    world.exchange?.loggedOut(plr.username)
}
