package game.bot.scripts

import api.predef.*
import game.bot.scripts.giantLair.GiantLairBotScript
import game.bot.scripts.giantLair.GiantLairBotScript.GiantLairData
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent

on(ServerLaunchEvent::class) {
    world.botManager.scriptManager.addScript<GiantLairData>(GiantLairBotScript::class) { bot, data ->
        GiantLairBotScript(bot, data)
    }
}
