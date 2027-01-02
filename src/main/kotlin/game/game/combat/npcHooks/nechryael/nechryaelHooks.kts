package game.combat.npcHooks.nechryael

import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Replaces the melee turns of the Nechryael and the Greater Nechryael with the native chance to summon a temporary
 * death spawn.
 *
 * @author lare96
 */
combat(1613, ImportedNpcs.npc(7278), ImportedNpcs.npc(11240)) {
    attack {
        combat.setAttackBonusType(EquipmentBonus.CRUSH_ATTACK)
        Nechryael.attack(npc, other)
    }
}
