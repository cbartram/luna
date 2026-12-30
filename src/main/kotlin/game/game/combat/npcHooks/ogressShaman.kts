package game.combat.npcHooks

import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.util.parser.impl.ImportedNpcs

// The ogress shamans of the Corsair Cove Dungeon.
combat(ImportedNpcs.npc(7991)) {
    attack { magic(CombatSpell.WIND_BOLT) }
}
