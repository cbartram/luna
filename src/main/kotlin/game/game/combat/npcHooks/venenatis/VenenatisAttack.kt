package game.combat.npcHooks.venenatis

import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.venenatis.VenenatisFight.Kind
import io.luna.game.model.LocalProjectile
import io.luna.game.model.Position
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.util.parser.impl.ImportedNpcs

/**
 * One attack of a Venenatis spider on [target]: a bite, or a projectile of ranged or magic, whose hit is rolled when
 * she spits it. In a group fight it hits the others near her too, each of them by where they stand.
 *
 * @author cbartram
 */
class VenenatisAttack(private val fight: VenenatisFight, target: Mob, val kind: Kind) :
    CombatAttack<Npc>(fight.boss, target, FROM_AFAR, fight.boss.combatDef().attackSpeed) {

    companion object {

        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, VenenatisFight.REACH)

        private const val RANGED_ANIMATION = 9989
        private const val MAGIC_ANIMATION = 9990
        private const val MELEE_ANIMATION = 9991

        private const val RANGED_SPIT = 2356
        private const val RANGED_HITS = 2357
        private const val MAGIC_SPIT = 2358
        private const val MAGIC_HITS = 2359

        /**
         * Client cycles, of which a tick has 30, until a projectile leaves her, and that it flies for each tile.
         */
        private const val LEAVES_AT = 25
        private const val CYCLES_PER_TILE = 2
    }

    override fun calculateDamage(other: Mob): CombatDamage = calculateDamage(other, kind)

    private fun calculateDamage(other: Mob, kind: Kind): CombatDamage {
        val prayer = when (kind) {
            Kind.MELEE -> CombatPrayer.PROTECT_FROM_MELEE
            Kind.RANGED -> CombatPrayer.PROTECT_FROM_MISSILES
            Kind.MAGIC -> CombatPrayer.PROTECT_FROM_MAGIC
        }
        val praying = other is Player && other.combat.prayers.isActive(prayer)
        return CombatDamageRequest.builder(attacker, other, kind.style)
            .setBaseMaxHit(fight.stats.maxHit(kind.style, praying, fight.livingSpiderlings() > 0))
            .ignoreProtectionPrayers()
            .build().resolve()
    }

    override fun attack() {
        // Everybody is hit by what she does now, before the attack moves her round on.
        val hits = fight.victims(victim).map { target ->
            if (target === victim) kind to nextDamage
            else fight.choose(target).let { it to calculateDamage(target, it) }
        }
        fight.onAttack(kind, victim)
        val animation = when (kind) {
            Kind.MELEE -> MELEE_ANIMATION
            Kind.RANGED -> RANGED_ANIMATION
            Kind.MAGIC -> MAGIC_ANIMATION
        }
        attacker.animation(Animation(ImportedNpcs.animation(animation), AnimationPriority.HIGH))
        for ((kind, damage) in hits) {
            if (kind == Kind.MELEE) damage.victim.submitAction(CombatDamageAction(damage, this, true))
            else spit(damage.victim, damage, kind)
        }
    }

    private fun spit(target: Mob, damage: CombatDamage, kind: Kind) {
        val ranged = kind == Kind.RANGED
        val source: Position = attacker.position.translate(2, 2)
        val landsAt = LEAVES_AT + CYCLES_PER_TILE * source.computeLongestDistance(target.position).coerceAtLeast(1)
        LocalProjectile.followEntity(attacker.context)
            .setSourceEntity(attacker)
            .setSourcePosition(source)
            .setTargetEntity(target)
            .setId(ImportedNpcs.graphic(if (ranged) RANGED_SPIT else MAGIC_SPIT))
            .setTiming(LEAVES_AT, landsAt)
            .setStartHeight(37)
            .setEndHeight(31)
            .setInitialSlope(14)
            .build()
            .display()
        target.combat.impacts.schedule((landsAt + 29) / 30, {
            if (fight.mayHit(target)) {
                target.graphic(Graphic(ImportedNpcs.graphic(if (ranged) RANGED_HITS else MAGIC_HITS),
                                       if (ranged) 30 else 90, 0))
                // A cast that misses shows a 0, as for other NPC magic.
                val shown = if (damage.amount.isPresent) damage
                    else CombatDamageRequest.zero(attacker, target, CombatDamageType.MAGIC).resolve()
                target.submitAction(CombatDamageAction(shown, this, true))
            }
        }, {})
    }
}
