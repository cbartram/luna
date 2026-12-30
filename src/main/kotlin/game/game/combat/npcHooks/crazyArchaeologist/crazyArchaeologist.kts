package game.combat.npcHooks.crazyArchaeologist

import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.combat.npcHooks.crazyArchaeologist.CrazyArchaeologistAttack.Companion.CRAZY_ARCHAEOLOGIST
import game.combat.npcHooks.crazyArchaeologist.CrazyArchaeologistAttack.Kind

combat(CRAZY_ARCHAEOLOGIST) {
    attack { CrazyArchaeologistAttack(npc, other, Kind.choose(npc, other, rand())) }
}
