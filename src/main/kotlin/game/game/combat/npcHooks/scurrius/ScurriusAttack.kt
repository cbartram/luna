package game.combat.npcHooks.scurrius

import game.combat.npcHooks.scurrius.ScurriusFight.Phase
import game.player.Sound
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
import java.util.Random

/**
 * One attack of Scurrius on [target].
 *
 * The tail is an ordinary melee attack. Bolts and fur are projectiles, whose hit is rolled when they arrive, so that
 * the prayer of that moment counts. Bricks and calls for rats deal no damage by themselves.
 *
 * @author cbartram
 */
class ScurriusAttack(private val fight: ScurriusFight, target: Mob, val kind: Kind) :
    CombatAttack<Npc>(fight.boss, target,
                      if (kind == Kind.TAIL) InteractionPolicy.STANDARD_SIZE else FROM_AFAR, speed(fight.phase)) {

    /**
     * The attacks, with their Old School animations in general, while he eats and while he rages.
     */
    enum class Kind(private val usual: List<Int>, private val eating: Int, private val raging: Int,
                    val style: CombatDamageType? = null) {
        TAIL(listOf(10692, 10693), -1, -1, CombatDamageType.MELEE),
        FUR(listOf(10694), 10695, 10694, CombatDamageType.RANGED),
        BOLT(listOf(10696), 10697, 10696, CombatDamageType.MAGIC),
        STOMP(listOf(10698), 10699, 10698),
        CALL(listOf(10700), 10703, 10701);

        /**
         * Returns an animation of this attack for [phase].
         */
        fun animation(phase: Phase): Int = ImportedNpcs.animation(when (phase) {
            Phase.EATING -> eating
            Phase.RAGING -> raging
            else -> usual.random()
        })

        companion object {

            /**
             * One of so many attacks is a stomp.
             */
            private const val STOMP_CHANCE = 12

            /**
             * Returns what he attacks with next in [phase], apart from calls for rats.
             */
            fun choose(phase: Phase, random: Random): Kind = when {
                random.nextInt(STOMP_CHANCE) == 0 -> STOMP
                phase == Phase.BRAWLING -> TAIL
                random.nextBoolean() -> FUR
                else -> BOLT
            }
        }
    }

    companion object {

        /**
         * Reaches every corner of the lair from every other. The engine allows no longer reach.
         */
        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, Position.VIEWING_DISTANCE)

        val BOLT_LEAVES = ImportedNpcs.graphic(2638)
        val BOLT_LEAVES_EATING = ImportedNpcs.graphic(2639)
        val BOLT = ImportedNpcs.graphic(2640)
        val BOLT_HITS = ImportedNpcs.graphic(2641)
        val FUR = ImportedNpcs.graphic(2642)
        val FUR_HITS = ImportedNpcs.graphic(2643)
        val BRICKS = ImportedNpcs.graphic(2644)

        /**
         * Client cycles, of which a tick has 30, until fur and bolts leave him.
         */
        private const val FUR_LEAVES_AT = 15
        private const val BOLT_LEAVES_AT = 32

        /**
         * Returns the ticks between two attacks in [phase].
         */
        fun speed(phase: Phase) = if (phase == Phase.RAGING) 3 else 4

        /**
         * Returns the ticks from an attack in [phase] until its projectile arrives.
         */
        fun flight(phase: Phase) = if (phase == Phase.RAGING) 4 else 5
    }

    override fun calculateDamage(other: Mob): CombatDamage =
        if (kind == Kind.TAIL) roll(other, CombatDamageType.MELEE, fight.strength.tail)
        else CombatDamageRequest.zero(attacker, other).resolve()

    override fun getNpcAttackSound() = when (kind) {
        Kind.TAIL, Kind.CALL -> Sound.RAT_ATTACK.id
        Kind.BOLT -> Sound.KALTHITE_LIGHTNING.id
        else -> Sound.NO_SOUND.id
    }

    override fun attack() {
        val phase = fight.phase
        attacker.animation(Animation(kind.animation(phase), AnimationPriority.HIGH))
        if (phase == Phase.EATING) {
            fight.lookAtFood()
        }
        when (kind) {
            Kind.TAIL -> victim.combat.impacts.schedule(1, { if (canHit(victim)) land(nextDamage) }, {})
            Kind.FUR -> launch(FUR, FUR_LEAVES_AT, flight(phase)) {
                land(FUR_HITS, CombatDamageType.RANGED, fight.strength.fur)
            }
            Kind.BOLT -> {
                attacker.graphic(Graphic(if (phase == Phase.EATING) BOLT_LEAVES_EATING else BOLT_LEAVES))
                launch(BOLT, BOLT_LEAVES_AT, flight(phase)) {
                    land(BOLT_HITS, CombatDamageType.MAGIC, fight.strength.bolt)
                }
            }
            Kind.STOMP -> fight.dropBricks(this)
            Kind.CALL -> fight.callRats()
        }
        fight.onAttack(kind)
    }

    /**
     * Sends a projectile to the target, and calls [arrive] after [ticks].
     */
    private fun launch(projectile: Int, leavesAt: Int, ticks: Int, arrive: () -> Unit) {
        LocalProjectile.followEntity(attacker.context)
            .setSourceEntity(attacker)
            .setSourcePosition(attacker.position.translate(1, 1))
            .setTargetEntity(victim)
            .setId(projectile)
            .setTiming(leavesAt, ticks * 30)
            .setStartHeight(80)
            .setEndHeight(31)
            .setInitialSlope(16)
            .build()
            .display()
        victim.combat.impacts.schedule(ticks, arrive, {})
    }

    /**
     * Whether an attack that is on its way still reaches [target]. It does not follow a player who got away.
     */
    private fun canHit(target: Mob) = fight.isFighting() && (target !is Player || Scurrius.isInside(target))

    private fun land(graphic: Int, type: CombatDamageType, maxHit: Int) {
        val target = victim
        if (!canHit(target)) return
        target.graphic(Graphic(graphic, 50, 0))
        val damage = roll(target, type, maxHit)
        // A missed bolt shows a zero, as other magic of NPCs does.
        land(if (damage.amount.isPresent) damage else CombatDamageRequest.zero(attacker, target, type).resolve())
    }

    private fun land(damage: CombatDamage) {
        damage.victim.submitAction(CombatDamageAction(damage, this, true))
    }

    private fun roll(target: Mob, type: CombatDamageType, maxHit: Int): CombatDamage =
        CombatDamageRequest.builder(attacker, target, type).setBaseMaxHit(maxHit).build().resolve()

    /**
     * Hits [player] with a brick, which never misses.
     */
    fun hitWithBrick(player: Player) {
        land(CombatDamageRequest.builder(attacker, player, CombatDamageType.MELEE)
                 .setBaseAccuracy(1.0)
                 .setBaseMaxHit(0)
                 .setFlatBonusDamage(Scurrius.BRICK_DAMAGE.random())
                 .ignoreProtectionPrayers()
                 .build().resolve())
    }
}
