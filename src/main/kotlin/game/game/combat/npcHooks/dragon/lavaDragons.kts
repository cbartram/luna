package game.combat.npcHooks.dragon

import api.combat.npc.NpcCombatHandler.combat
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Lava dragons fight as the chromatic dragons do. They have no Magic level, so their breath needs no accuracy roll.
 *
 * @author cbartram
 */
combat(ImportedNpcs.npc(6593)) {
    afterRetaliate { enemy, action -> DragonCombat.retaliate(this, enemy, action) }
    attack { DragonCombat.attack(this, metal = false, sure = true) }
}
