package game.combat.npcHooks.callisto

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import io.luna.util.parser.impl.ImportedNpcs

val callisto = ImportedNpcs.npc(6609)

MonsterStyles.watch(callisto) { CallistoFight.styleOf(it) }
MonsterMemory.warnOfSpecial(callisto, CallistoFight.knockbackDamage(0, false))

combat(callisto) {
    attack { CallistoFight.of(npc, CallistoStats.CALLISTO).attack(other) }
    // He has no animation to block with.
    defend {
        animationId = null
        damage = CallistoFight.of(npc, CallistoStats.CALLISTO).guaranteeHold(source, damage)
    }
}
