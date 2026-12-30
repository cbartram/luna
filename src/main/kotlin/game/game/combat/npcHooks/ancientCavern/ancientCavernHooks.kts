package game.combat.npcHooks.ancientCavern

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.combat.npcHooks.dragon.DragonFireCombatAttack
import io.luna.game.model.mob.Npc
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.util.parser.impl.ImportedNpcs

// The brutal green dragons bite when they can reach, and cast or breathe fire from as far as they see.
combat(ImportedNpcs.npc(2918)) {
    attack {
        val attacks = ArrayList<CombatAttack<Npc>>(3)
        if (canReachMelee()) {
            combat.setAttackBonusType(EquipmentBonus.STAB_ATTACK)
            attacks += melee()
        }
        attacks += AncientCavernAttacks.magic(npc, other, CombatSpell.WATER_BLAST)
        attacks += DragonFireCombatAttack(npc, other, range = AncientCavernAttacks.RANGE)
        attacks.random()
    }
}

// The mithril dragons have the attacks of the brutal dragons and shoot as well.
combat(ImportedNpcs.npc(2919)) {
    attack {
        val attacks = ArrayList<CombatAttack<Npc>>(4)
        if (canReachMelee()) {
            combat.setAttackBonusType(EquipmentBonus.STAB_ATTACK)
            attacks += melee()
        }
        attacks += AncientCavernAttacks.magic(npc, other, CombatSpell.WATER_BLAST)
        attacks += AncientCavernAttacks.ranged(npc, other)
        attacks += DragonFireCombatAttack(npc, other, range = AncientCavernAttacks.RANGE)
        attacks.random()
    }
}
