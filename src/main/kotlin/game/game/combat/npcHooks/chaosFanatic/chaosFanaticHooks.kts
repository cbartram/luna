package game.combat.npcHooks.chaosFanatic

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.combat.npcHooks.chaosFanatic.ChaosFanaticAttack.Companion.CHAOS_FANATIC
import io.luna.game.model.mob.combat.damage.CombatDamageType

MonsterStyles.watch(CHAOS_FANATIC) { CombatDamageType.MAGIC }
MonsterMemory.warnOfSpecial(CHAOS_FANATIC, ChaosFanaticAttack.EXPLOSION_MAX_HIT)

combat(CHAOS_FANATIC) {
    damageExperienceMultiplier = 1.125
    attack { ChaosFanaticAttack(npc, other, ChaosFanaticAttack.choose(npc, rand())) }
}
