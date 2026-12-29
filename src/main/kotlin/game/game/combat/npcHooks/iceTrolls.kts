package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Corresponding revision 377 ice troll variants share their native crushing melee attack.
 * The bonus is selected for each turn because ordinary combat cleanup clears temporary bonus overrides.
 *
 * @author lare96
 */
val ICE_TROLL_IDS = intArrayOf(1560, 1561, 1562, 1563, 1564, 1565, 1566,
    1936, 1937, 1938, 1939, 1940, 1941, 1942)

/**
 * The runts, males and grunts of the Fremennik Isles, by their Old School numbers, which crush as well. The females throw
 * rocks, see throwerTroll.kts.
 */
val FREMENNIK_ICE_TROLLS = listOf(1874, 1875, 5823, 5824, 5826, 5828, 5829, 5831)

combat(*ICE_TROLL_IDS, *FREMENNIK_ICE_TROLLS.map { ImportedNpcs.npc(it) }.toIntArray()) {
    attack {
        combat.setAttackBonusType(EquipmentBonus.CRUSH_ATTACK)
        melee()
    }
}
