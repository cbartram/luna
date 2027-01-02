package game.combat.npcHooks.obor

import api.bot.action.eating.MonsterMemory
import api.bot.action.prayer.MonsterStyles
import api.combat.npc.NpcCombatHandler.combat
import api.predef.*
import game.combat.npcHooks.obor.OborAttack.Companion.OBOR
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.combat.CombatSpell.EARTH_BLAST
import io.luna.game.model.mob.combat.CombatSpell.EARTH_BOLT
import io.luna.game.model.mob.combat.CombatSpell.EARTH_STRIKE
import io.luna.game.model.mob.combat.CombatSpell.EARTH_WAVE

MonsterStyles.watch(OBOR) { OborAttack.styleOf(it) }
MonsterMemory.warnOfSpecial(OBOR, OborAttack.STAMP_MAX_HIT)

combat(OBOR) {
    damageExperienceMultiplier = 1.075
    spellWeakness = listOf(EARTH_STRIKE, EARTH_BOLT, EARTH_BLAST, EARTH_WAVE).associateWith { 0.2 }
    attack {
        // His club crushes, his rocks ask for the defence against arrows.
        npc.combat.setAttackBonusType(EquipmentBonus.CRUSH_ATTACK)
        OborAttack.next(npc, other)
    }
}
