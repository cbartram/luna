package game.combat.npcHooks.callisto

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs

val artio = ImportedNpcs.npc(11992)

MonsterStyles.watch(artio) { CallistoFight.styleOf(it) }
MonsterMemory.warnOfSpecial(artio, CallistoFight.knockbackDamage(0, false))

combat(artio) {
    attack { CallistoFight.of(npc, CallistoStats.ARTIO).attack(other) }
    // She has no animation to block with.
    defend {
        animationId = null
        damage = CallistoFight.of(npc, CallistoStats.ARTIO).guaranteeHold(source, damage)
    }
}
