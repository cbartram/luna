package game.combat.npcHooks.callisto

import game.player.Sound
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType

/**
 * One attack of a bear in [fight] on [target]. A bite needs the bear to stand next to its target, which it walks up to.
 *
 * @author cbartram
 */
class CallistoAttack(private val fight: CallistoFight, target: Mob, val kind: Kind) :
    CombatAttack<Npc>(fight.npc, target, if (kind == Kind.MELEE) bitePolicy else FROM_AFAR,
                      if (kind == Kind.ROAR) CallistoFight.ROAR_TICKS else fight.npc.combatDef().attackSpeed) {

    enum class Kind { MELEE, RANGED, KNOCKBACK, ROAR }

    companion object {

        /**
         * How close the bear has to be to bite.
         */
        val bitePolicy = InteractionPolicy(InteractionType.SIZE, 1)

        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, CallistoFight.RANGE)
    }

    override fun calculateDamage(other: Mob): CombatDamage = when (kind) {
        Kind.MELEE -> fight.melee(other)
        Kind.RANGED -> fight.ranged(other)
        else -> CombatDamageRequest.zero(attacker, other).resolve()
    }

    override fun getNpcAttackSound() = Sound.BEAR_ATTACK.id

    override fun attack() = fight.perform(this, victim, nextDamage)
}
