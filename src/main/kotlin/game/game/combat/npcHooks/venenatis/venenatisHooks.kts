package game.combat.npcHooks.venenatis

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import api.predef.*

for (stats in listOf(Spindel.STATS, Venenatis.STATS)) {

    // She bites whoever stands next to her, and otherwise attacks with the style of her round.
    MonsterStyles.watch(stats.bossId) { boss ->
        boss.combat.target?.let { VenenatisFight.styleAgainst(boss, it) } ?: VenenatisFight.styleOf(boss)
    }
    MonsterMemory.warnOfSpecial(stats.bossId, stats.rangedMax)

    combat(stats.bossId) {
        attack {
            val fight = VenenatisFight.of(npc, stats)
            VenenatisAttack(fight, other, fight.choose(other))
        }
        // She has no animation to block with, and one would cut her attacks short.
        defend { animationId = null }
    }

    combat(stats.spiderlingId) {
        attack { SpiderlingAttack(npc, other) }
    }
}
