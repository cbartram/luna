package game.combat.npcHooks.bryophyta

import engine.combat.status.hooks.PoisonStatusEffect
import game.content.bryophyta.BryophytaLair
import game.player.Sound
import io.luna.game.model.LocalProjectile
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
import java.util.Random
import java.util.concurrent.ThreadLocalRandom

/**
 * One attack of Bryophyta on [target]: a blow if it stands next to her, or a spell that reaches every corner of her lair.
 *
 * The prayer against either blocks all of its damage. Any attack that arrives may poison, also through a prayer.
 *
 * @author cbartram
 */
class BryophytaAttack(npc: Npc, target: Mob, val isSpell: Boolean) :
    CombatAttack<Npc>(npc, target, if (isSpell) FROM_AFAR else InteractionPolicy.STANDARD_SIZE,
                      npc.combatDef().attackSpeed) {

    companion object {

        const val SPELL_MAX_HIT = 10

        /**
         * One attack in so many poisons. The wiki names no chance, so this is the one of poisoned weapons.
         */
        const val POISON_ROLLS = 4

        /**
         * A poison that starts with 8 damage.
         */
        const val POISON_SEVERITY = 40

        /**
         * Client cycles, of which a tick has 30, until the spell leaves her hand.
         */
        private const val LEAVES_AT = 51

        private const val PROJECTILE = 139
        private const val IMPACT = 140
        private const val SPLASH = 85
        private const val IMPACT_HEIGHT = 100

        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, 15)

        /**
         * Returns whether her next attack on somebody is a spell. She uses either attack on those [inReach] of her arms,
         * and only spells on others, because she never takes a step.
         */
        fun choosesSpell(inReach: Boolean, random: Random): Boolean = !inReach || random.nextBoolean()

        /**
         * Whether [target] stands beside [boss]. Nobody can strike over the corner.
         */
        fun isInReach(boss: Npc, target: Mob): Boolean {
            val feet = 0 until BryophytaFight.SIZE
            val beside = setOf(-1, BryophytaFight.SIZE)
            val x = target.position.x - boss.position.x
            val y = target.position.y - boss.position.y
            return boss.position.z == target.position.z && (x in feet && y in beside || y in feet && x in beside)
        }

        /**
         * Returns the client cycle in which her spell reaches a target that is [distance] tiles away.
         */
        fun spellLandsAt(distance: Int): Int = LEAVES_AT + 5 + 10 * distance

        /**
         * Returns the attack that [boss] makes next on [target].
         */
        fun next(boss: Npc, target: Mob): BryophytaAttack =
            BryophytaAttack(boss, target, choosesSpell(isInReach(boss, target), ThreadLocalRandom.current()))
    }

    override fun calculateDamage(other: Mob): CombatDamage =
        CombatDamageRequest.builder(attacker, other, if (isSpell) CombatDamageType.MAGIC else CombatDamageType.MELEE)
            .setBaseMaxHit(if (isSpell) SPELL_MAX_HIT else attacker.combatDef().maximumHit).build().resolve()

    override fun getNpcAttackSound() = if (isSpell) Sound.EARTHBLAST_CAST_AND_FIRE.id else Sound.MOSS_GIANT_ATTACK.id

    override fun attack() {
        if (isSpell) cast() else strike()
        BryophytaFight.of(attacker).countAttack(victim)
    }

    private fun strike() {
        attacker.animation(Animation(attacker.combatDef().attackAnimation, AnimationPriority.HIGH))
        victim.submitAction(CombatDamageAction(nextDamage, this, true))
        poison()
    }

    private fun cast() {
        attacker.animation(Animation(ImportedNpcs.animation(7173), AnimationPriority.HIGH))
        val target = victim
        val landsAt = spellLandsAt(attacker.position.computeFootprintDistance(target.position, BryophytaFight.SIZE, 1))
        LocalProjectile.followEntity(attacker.context)
            .setSourceEntity(attacker)
            .setSourcePosition(attacker.position)
            .setTargetEntity(target)
            .setId(PROJECTILE)
            .setTiming(LEAVES_AT, landsAt)
            .setStartHeight(70)
            .setEndHeight(31)
            .setInitialSlope(16)
            .build()
            .display()
        val damage = nextDamage
        target.combat.impacts.schedule((landsAt + 29) / 30, {
            if (attacker.isAlive && target.isAlive && BryophytaLair.canFight(attacker, target)) land(target, damage)
        }, {})
    }

    private fun land(target: Mob, damage: CombatDamage) {
        val hits = damage.amount.isPresent
        target.graphic(Graphic(if (hits) IMPACT else SPLASH, IMPACT_HEIGHT, 0))
        if (hits && target is Player) target.playSound(Sound.EARTHBLAST_HIT)
        val shown = if (hits) damage
            else CombatDamageRequest.zero(attacker, target, CombatDamageType.MAGIC).resolve()
        target.submitAction(CombatDamageAction(shown, this, true))
        poison()
    }

    private fun poison() {
        val target = victim as? Player ?: return
        if (ThreadLocalRandom.current().nextInt(POISON_ROLLS) == 0) {
            target.status.add(PoisonStatusEffect(target, POISON_SEVERITY))
        }
    }
}
