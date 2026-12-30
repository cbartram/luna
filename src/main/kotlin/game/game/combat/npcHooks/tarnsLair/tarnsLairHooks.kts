package game.combat.npcHooks.tarnsLair

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.obj.entrances.TarnsLair
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.MagicCombatAttack
import io.luna.util.parser.impl.ImportedNpcs

// The skeleton mages of Tarn's Lair cast Earth Blast from a distance and hit with their weapon up close.
combat(ImportedNpcs.npc(TarnsLair.SKELETON_MAGE)) {
    attack {
        if (canReachMelee() && java.util.concurrent.ThreadLocalRandom.current().nextBoolean()) {
            melee()
        } else {
            val look = CombatSpell.EARTH_BLAST.def
            object : MagicCombatAttack<Npc>(npc, other, Animation(npc.combatDef().attackAnimation), null,
                look.projectile, look.endGraphic, look.endSound, CombatSpell.EARTH_BLAST,
                npc.combatDef().attackSpeed, 8) {

                override fun spellMaxHit(): Int = 12
            }
        }
    }
}
