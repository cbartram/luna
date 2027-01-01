package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import api.combat.player.PlayerCombatHandler.playerStopAttack
import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.iorwerthDungeon.IorwerthDungeonMonsters
import game.skill.slayer.SlayerLevels
import game.skill.slayer.TaskOnlyAreas
import io.luna.game.event.impl.ServerStateChangedEvent.ServerLaunchEvent
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.PlayerMeleeCombatAttack
import io.luna.game.model.mob.combat.attack.PlayerRangedCombatAttack

// Blades do not reach a kraken. Any other attack that may be made on a whirlpool brings its kraken up.
playerStopAttack { attack ->
    val npc = attack.victim as? Npc
    if (npc == null || (npc.id != CaveKrakens.KRAKEN && npc.id != CaveKrakens.WHIRLPOOL)) {
        false
    } else if (attack is PlayerMeleeCombatAttack) {
        sendMessage("You can't reach the kraken with that. Use magic.")
        true
    } else {
        if (TaskOnlyAreas.permits(this, npc) && SlayerLevels.failureMessage(this, npc) == null &&
            KrakenWeapons.tridentRefusal(this, npc) == null) {
            CaveKrakens.wake(npc, this)
        }
        false
    }
}

combat(CaveKrakens.KRAKEN) {
    attack {
        IorwerthDungeonMonsters.cast(npc, other, CombatSpell.WATER_BLAST, CaveKrakens.RANGE)
    }
    defend {
        when (source) {
            is PlayerMeleeCombatAttack -> damage = null
            // Arrows do a seventh of their damage.
            is PlayerRangedCombatAttack -> damage = damage?.let { it.cappedAt(it.rawAmount / 7) }
        }
    }
}

on(ServerLaunchEvent::class) {
    world.schedule(1) { CaveKrakens.process() }
}
