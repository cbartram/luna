package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.AmmoType
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.MagicCombatAttack
import io.luna.util.parser.impl.ImportedNpcs

// The Zamorak rangers and mages of the Ourania Cave.
combat(ImportedNpcs.npc(7420), ImportedNpcs.npc(7421)) {
    attack { ranged(AmmoType.MITHRIL_ARROW) }
}

combat(ImportedNpcs.npc(7422), ImportedNpcs.npc(7423)) {
    attack {
        object : MagicCombatAttack<Npc>(npc, other, CombatSpell.FIRE_BOLT, npc.combatDef().attackSpeed) {
            override fun spellMaxHit(): Int = attacker.combatDef().maximumHit
        }
    }
}
