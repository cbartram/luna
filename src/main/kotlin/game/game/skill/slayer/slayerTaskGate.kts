package game.skill.slayer

import api.combat.player.PlayerCombatHandler.playerStopAttack
import io.luna.game.model.mob.Npc

/**
 * Stops a player's attack on a monster in a task only place when their Slayer task does not count it.
 */
playerStopAttack { attack ->
    val failure = (attack.victim as? Npc)?.let { TaskOnlyAreas.failureMessage(this, it) }
    if (failure == null) false else {
        sendMessage(failure)
        true
    }
}
