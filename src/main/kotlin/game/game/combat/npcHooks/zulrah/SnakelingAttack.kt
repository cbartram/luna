package game.combat.npcHooks.zulrah

import game.player.Sound
import io.luna.game.model.LocalProjectile
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * A bite or a spell of a [snakeling], depending on which kind it is.
 *
 * @author cbartram
 */
class SnakelingAttack(snakeling: Npc, target: Mob) :
    CombatAttack<Npc>(snakeling, target, if (casts(snakeling)) FROM_AFAR else InteractionPolicy.STANDARD_SIZE,
                      snakeling.combatDef().attackSpeed) {

    private companion object {
        val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, 10)
        const val ATTACKS = 1741
        const val SPELL = 1230
        const val LEAVES_AT = 15
        const val CYCLES_PER_TILE = 5

        fun casts(snakeling: Npc) = (snakeling as? Snakeling)?.casts ?: false
    }

    private val casts = casts(snakeling)

    override fun getNpcAttackSound(): Int = Sound.SNAKE_ATTACK.id

    override fun calculateDamage(other: Mob): CombatDamage =
        CombatDamageRequest.builder(attacker, other, if (casts) CombatDamageType.MAGIC else CombatDamageType.MELEE)
            .setBaseMaxHit(attacker.combatDef().maximumHit)
            .build().resolve()

    override fun attack() {
        attacker.animation(Animation(ImportedNpcs.animation(ATTACKS), AnimationPriority.HIGH))
        if (casts) cast() else victim.submitAction(CombatDamageAction(nextDamage, this, true))
    }

    private fun cast() {
        val target = victim
        val damage = nextDamage
        val landsAt = LEAVES_AT + 15 + CYCLES_PER_TILE * attacker.position.computeLongestDistance(target.position)
        LocalProjectile.followEntity(attacker.context)
            .setSourceEntity(attacker)
            .setTargetEntity(target)
            .setId(ImportedNpcs.graphic(SPELL))
            .setTiming(LEAVES_AT, landsAt)
            .setStartHeight(20)
            .setEndHeight(31)
            .setInitialSlope(14)
            .build()
            .display()
        target.combat.impacts.schedule((landsAt + 29) / 30, {
            val shown = if (damage.amount.isPresent) damage
                else CombatDamageRequest.zero(attacker, target, CombatDamageType.MAGIC).resolve()
            target.submitAction(CombatDamageAction(shown, this, true))
        }, {})
    }
}
