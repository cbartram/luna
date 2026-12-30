package game.combat.npcHooks.revenants

import api.combat.npc.NpcCombatHandler.combat
import io.luna.util.parser.impl.ImportedNpcs

combat(*intArrayOf(7881, 7931, 7932, 7933, 7934, 7935, 7936, 7937, 7938, 7939, 7940)
    .map { ImportedNpcs.npc(it) }.toIntArray()) {
    attack { Revenants.attack(this) }
}
