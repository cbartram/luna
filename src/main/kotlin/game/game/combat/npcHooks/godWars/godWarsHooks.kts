package game.combat.npcHooks.godWars

import api.combat.npc.NpcCombatHandler.combat
import api.combat.player.PlayerCombatHandler.playerStopAttack
import api.predef.*
import api.predef.ext.*
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.mob.Npc

playerStopAttack { attack ->
    val failure = (attack.victim as? Npc)?.let { GodWarsArmies.failureMessage(this, it, attack) }
    if (failure == null) false else {
        sendMessage(failure)
        true
    }
}

combat(*GodWarsArmies.npcIds) {
    attack { GodWarsArmies.attack(this) }
}

on(ServerLaunchEvent::class) { GodWarsArmies.start() }
