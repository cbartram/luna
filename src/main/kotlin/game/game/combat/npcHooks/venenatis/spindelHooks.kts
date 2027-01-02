package game.combat.npcHooks.venenatis

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import io.luna.game.model.mob.combat.damage.CombatDamageType

// She bites whoever stands next to her, and otherwise attacks with the style of her round.
MonsterStyles.watch(Spindel.ID) { spindel ->
    val target = spindel.combat.target
    if (target != null && spindel.position.computeFootprintDistance(target.position, spindel.size(), target.size()) == 1) {
        CombatDamageType.MELEE
    } else {
        VenenatisFight.styleOf(spindel)
    }
}
MonsterMemory.warnOfSpecial(Spindel.ID, Spindel.STATS.rangedMax)

combat(Spindel.ID) {
    attack {
        val fight = VenenatisFight.of(npc, Spindel.STATS)
        VenenatisAttack(fight, other, fight.choose(other))
    }
    // She has no animation to block with, and one would cut her attacks short.
    defend { animationId = null }
}

combat(Spindel.SPIDERLING) {
    attack { SpiderlingAttack(npc, other) }
}
