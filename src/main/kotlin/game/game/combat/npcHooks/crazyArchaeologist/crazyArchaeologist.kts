package game.combat.npcHooks.crazyArchaeologist

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.death.DeathHookHandler
import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.combat.npcHooks.crazyArchaeologist.CrazyArchaeologistAttack.Companion.CRAZY_ARCHAEOLOGIST
import game.combat.npcHooks.crazyArchaeologist.CrazyArchaeologistAttack.Kind

MonsterStyles.watch(CRAZY_ARCHAEOLOGIST) { CrazyArchaeologistAttack.style(it) }
MonsterMemory.warnOfSpecial(CRAZY_ARCHAEOLOGIST, CrazyArchaeologistAttack.RAIN_MAX_HIT)

combat(CRAZY_ARCHAEOLOGIST) {
    damageExperienceMultiplier = 1.25
    attack { CrazyArchaeologistAttack(npc, other, Kind.choose(npc, other, rand())) }
}

DeathHookHandler.addNpcHook(CRAZY_ARCHAEOLOGIST) {
    preDeath(reset = false) { victim.speak("Ow!") }
    DeathHookHandler.defaultNpcHook?.invoke(this)
}
