package game.bot.scripts.combat

import api.bot.action.PkFightStats
import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

// Every half hour the log tells how bots of each combat bracket and kind did in their fights against players.
on(ServerLaunchEvent::class) { world.schedule(3000) { PkFightStats.live.log() } }
