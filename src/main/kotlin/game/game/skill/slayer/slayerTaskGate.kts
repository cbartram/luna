package game.skill.slayer

import api.bot.isRealBot
import api.combat.player.PlayerCombatHandler.playerStopAttack
import api.predef.ext.*
import io.luna.game.model.mob.Npc

/**
 * Stops a player's attack on a monster in a task only place when their Slayer task does not count it. A guardian with
 * words of their own says them in a dialogue. The chat box names the rule for the others, and for a player who only hits
 * back, whom a dialogue for every hit would stop from leaving.
 */
playerStopAttack { attack ->
    val npc = attack.victim as? Npc
    val place = npc?.let { TaskOnlyAreas.closedPlace(this, it) }
    if (npc == null || place == null) false else {
        val refusal = if (isRealBot() || npc.combat.target === this) null else GuardianWords.refusal(place, this, npc.id)
        if (refusal == null) {
            TaskOnlyAreas.failureMessage(this, npc)?.let { sendMessage(it) }
        } else {
            newDialogue().npc(refusal.speaker, *refusal.lines).open()
        }
        true
    }
}
