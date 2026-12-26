package game.content.bossGroup

import api.bot.boss.PlayerBossGroups
import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerReadyEvent

/**
 * Calls a group of bots together for a boss, and leads it.
 */
cmd("group") {
    when (args.firstOrNull()?.lowercase()) {
        null -> BossGroupMenu.open(plr)
        "go" -> BossGroupMenu.go(plr)
        "who" -> BossGroupMenu.who(plr)
        "leave" -> BossGroupMenu.leave(plr)
        "disband" -> BossGroupMenu.disband(plr)
        else -> plr.sendMessage("Use ::group, or ::group with go, who, leave or disband.")
    }
}

on(ServerReadyEvent::class) {
    world.schedule(3) { PlayerBossGroups.review() }
}
