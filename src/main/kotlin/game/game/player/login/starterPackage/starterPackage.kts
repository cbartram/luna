package game.player.login.starterPackage

import api.bot.isRealBot
import api.bot.webwalk.walk.DramenStaff
import api.predef.*
import game.player.login.firstLogin
import game.player.login.firstLoginHelpDue
import io.luna.game.event.impl.LoginEvent

on(LoginEvent::class) {
    if (plr.firstLogin) {
        StarterKit.firstLogin(plr)
    } else if (plr.firstLoginHelpDue) {
        StarterKit.showHelp(plr)
    }
}

// Every bot owns a Dramen staff for the fairy rings, new ones and those saved without one.
on(LoginEvent::class) {
    val player = plr
    if (player.isRealBot()) {
        DramenStaff.give(player)
        DramenStaff.handBack(player)
    }
}
