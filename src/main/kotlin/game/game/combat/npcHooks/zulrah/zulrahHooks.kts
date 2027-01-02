package game.combat.npcHooks.zulrah

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.util.parser.impl.ImportedNpcs

// Her attacks run on the timer of the fight, see ZulrahFight.
for (form in ZulrahForm.values()) {
    combat(form.id) {
        spellWeakness = listOf(CombatSpell.FIRE_STRIKE, CombatSpell.FIRE_BOLT, CombatSpell.FIRE_BLAST, CombatSpell.FIRE_WAVE)
            .associateWith { 0.5 }
        defend {
            (npc as? Zulrah)?.let { damage = it.fight.defend(damage, source) }
            // One would cut her attacks short.
            animationId = null
        }
    }
}

combat(ImportedNpcs.npc(Snakeling.MELEE), ImportedNpcs.npc(Snakeling.MAGIC)) {
    attack { SnakelingAttack(npc, other) }
}
