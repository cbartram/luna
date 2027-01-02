package game.combat.npcHooks.obor

import api.predef.ext.schedule
import engine.combat.prayer.CombatPrayer
import game.combat.npcHooks.Knockback
import game.content.obor.OborLair
import game.player.Sound
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.EntityType
import io.luna.game.model.LocalGraphic
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.PursuitAction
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
import kotlin.math.roundToInt

/**
 * One attack of Obor on [target].
 *
 * Next to his target he mostly swings his club, which Protect from Melee blocks. A swing can throw the target back, and
 * such a target can end up on the ground. From any distance he stamps his feet, so that rocks fall on the way to the
 * target. Protect from Missiles halves their damage. After a stamp from afar he can come closer: always against Protect
 * from Missiles, otherwise one time in three.
 *
 * @author cbartram
 */
class OborAttack(npc: Npc, target: Mob, val kind: Kind) :
    CombatAttack<Npc>(npc, target, if (kind == Kind.SWING) BESIDE else FROM_AFAR, npc.combatDef().attackSpeed) {

    enum class Kind { SWING, STAMP }

    companion object {

        val OBOR = ImportedNpcs.npc(7416)

        const val SWING_MAX_HIT = 22
        const val STAMP_MAX_HIT = 26

        /**
         * One of so many swings throws the target back.
         */
        const val THROW_ODDS = 4

        /**
         * One of so many targets that are thrown back stays on the ground for a while.
         */
        const val KNOCKDOWN_ODDS = 3

        /**
         * How far a target can fly.
         */
        const val THROW_TILES = 5
        const val THROW_STUN_TICKS = 1
        const val KNOCKDOWN_STUN_TICKS = 3

        /**
         * Without Protect from Missiles he comes closer after one of so many stamps.
         */
        const val APPROACH_ODDS = 3

        /**
         * For how many ticks he walks towards his target after a stamp. Then he takes one more step if there is no wall
         * beside him, and waits for his next attack.
         */
        const val APPROACH_TICKS = 3

        /**
         * Ticks from the stamp until the first rock falls, and client cycles, of which a tick has 30, until the next one
         * does on the tile behind it.
         */
        private const val ROCKS_TICKS = 1
        private const val CYCLES_PER_ROCK = 6

        private val BESIDE = InteractionPolicy(InteractionType.SIZE, 1)
        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, 15)

        private val SWING_ANIMATION = ImportedNpcs.animation(4666)
        private val STAMP_ANIMATION = ImportedNpcs.animation(7183)
        private val KNOCKED_DOWN = ImportedNpcs.animation(7210)
        private val UNDER_ROCKS = ImportedNpcs.animation(7212)

        /**
         * The splash at his feet, a falling rock, and a hard blow.
         */
        private const val SPLASH = 140
        private const val ROCK = 60
        private const val BLOW = 98

        /**
         * Returns the next attack of Obor.
         *
         * @param beside Whether his target is close enough for his club.
         * @param blocksMelee Whether the target prays against melee, which makes him stamp more often.
         */
        fun choose(beside: Boolean, blocksMelee: Boolean, random: Random): Kind = when {
            !beside -> Kind.STAMP
            blocksMelee -> if (random.nextInt(2) == 0) Kind.STAMP else Kind.SWING
            else -> if (random.nextInt(3) == 0) Kind.STAMP else Kind.SWING
        }

        /**
         * Returns whether [npc] is close enough to [target] to hit it with his club.
         */
        fun isBeside(npc: Npc, target: Mob): Boolean = npc.world.collisionManager.reached(npc, target, BESIDE)

        /**
         * Returns the tiles on the way from a body of [size] tiles on [from] to the tile [to], which is the last one.
         */
        fun line(from: Position, size: Int, to: Position): List<Position> {
            val start = nearestTile(from, size, to)
            val steps = start.computeLongestDistance(to)
            return (1..steps).map { step ->
                Position(start.x + ((to.x - start.x) * step / steps.toDouble()).roundToInt(),
                         start.y + ((to.y - start.y) * step / steps.toDouble()).roundToInt(), to.z)
            }
        }

        /**
         * Returns the ticks from a stamp until the rocks hit a target that is [tiles] tiles away, which is when the last one
         * comes down.
         */
        fun hitTicks(tiles: Int): Int = ROCKS_TICKS + 1 + tiles * CYCLES_PER_ROCK / 30

        /**
         * Returns the tile under a body of [size] tiles on [from] that is the closest to [to].
         */
        fun nearestTile(from: Position, size: Int, to: Position): Position =
            Position(to.x.coerceIn(from.x, from.x + size - 1), to.y.coerceIn(from.y, from.y + size - 1), from.z)

        private fun prays(target: Mob, prayer: CombatPrayer) = target is Player && target.combat.prayers.isActive(prayer)

        /**
         * Chooses what [npc] does to [target] next.
         */
        fun next(npc: Npc, target: Mob, random: Random = ThreadLocalRandom.current()): OborAttack =
            OborAttack(npc, target, choose(isBeside(npc, target), prays(target, CombatPrayer.PROTECT_FROM_MELEE), random))

        /**
         * Returns the style that hurts the target of [npc] the most, which is the one to pray against.
         */
        fun styleOf(npc: Npc): CombatDamageType =
            if (npc.combat.target?.let { isBeside(npc, it) } == true) CombatDamageType.MELEE else CombatDamageType.RANGED

        /**
         * Rolls the damage of the rocks on [target].
         */
        fun rocks(npc: Npc, target: Mob, accuracy: Double? = null): CombatDamage {
            val halved = prays(target, CombatPrayer.PROTECT_FROM_MISSILES)
            val request = CombatDamageRequest.builder(npc, target, CombatDamageType.RANGED)
                .setBaseMaxHit(if (halved) STAMP_MAX_HIT / 2 else STAMP_MAX_HIT)
                .ignoreProtectionPrayers()
            if (accuracy != null) request.setBaseAccuracy(accuracy)
            return request.build().resolve()
        }

        /**
         * Rolls the damage of the club on [target].
         */
        fun swing(npc: Npc, target: Mob, accuracy: Double? = null): CombatDamage {
            val request = CombatDamageRequest.builder(npc, target, CombatDamageType.MELEE).setBaseMaxHit(SWING_MAX_HIT)
            if (accuracy != null) request.setBaseAccuracy(accuracy)
            return request.build().resolve()
        }
    }

    private val life = attacker.spawnCount

    override fun calculateDamage(other: Mob): CombatDamage =
        if (kind == Kind.SWING) swing(attacker, other) else rocks(attacker, other)

    override fun getNpcAttackSound() = Sound.GIANT_ATTACK.id

    override fun attack() {
        val target = victim
        val damage = nextDamage
        val random = ThreadLocalRandom.current()
        if (!canHurt(target)) return
        if (kind == Kind.SWING) {
            animate(SWING_ANIMATION)
            hitLater(0, target, damage)
            if (target is Player && random.nextInt(THROW_ODDS) == 0) throwBack(target, random)
        } else {
            val walks = !isBeside(attacker, target) &&
                    (prays(target, CombatPrayer.PROTECT_FROM_MISSILES) || random.nextInt(APPROACH_ODDS) == 0)
            stamp(target, damage)
            if (walks) approach(target)
        }
    }

    /**
     * Whether he still lives the life in which he made this attack, and [target] is where he can hurt it.
     */
    private fun canHurt(target: Mob): Boolean =
        attacker.spawnCount == life && attacker.isAlive && attacker.state == EntityState.ACTIVE && target.isAlive &&
                target.state == EntityState.ACTIVE && OborLair.canFight(attacker, target)

    private fun animate(id: Int) = attacker.animation(Animation(id, AnimationPriority.HIGH))

    private fun hitLater(ticks: Int, target: Mob, damage: CombatDamage) {
        target.combat.impacts.schedule(ticks, {
            if (canHurt(target)) target.submitAction(CombatDamageAction(damage, this, true))
        }, {})
    }

    private fun throwBack(target: Player, random: Random) {
        val source = nearestTile(attacker.position, attacker.size(), target.position)
        val flown = Knockback.throwBack(target, source, THROW_TILES, THROW_STUN_TICKS)
        // Somebody with a wall behind them keeps their feet.
        if (flown == 0 || random.nextInt(KNOCKDOWN_ODDS) != 0) return
        Knockback.stun(target, KNOCKDOWN_STUN_TICKS)
        target.combat.impacts.schedule(1, {
            if (canHurt(target)) {
                target.animation(Animation(KNOCKED_DOWN, AnimationPriority.HIGH))
                target.graphic(Graphic(BLOW, 100, 0))
                target.playSound(Sound.EARTH_GIANT_ATTACK)
                target.sendMessage("Obor knocks you to the ground!")
            }
        }, {})
    }

    private fun stamp(target: Mob, damage: CombatDamage) {
        animate(STAMP_ANIMATION)
        val view = ChunkUpdatableView.globalView()
        val feet = nearestTile(attacker.position, attacker.size(), target.position)
        LocalGraphic(attacker.context, SPLASH, 0, 40, feet, view).display()
        target.combat.impacts.schedule(ROCKS_TICKS, {
            if (canHurt(target)) {
                line(attacker.position, attacker.size(), target.position).forEachIndexed { step, tile ->
                    LocalGraphic(attacker.context, ROCK, 96, CYCLES_PER_ROCK * step, tile, view).display()
                }
                if (target is Player) target.playSound(Sound.STONE_IMPACT)
            }
        }, {})
        target.combat.impacts.schedule(hitTicks(feet.computeLongestDistance(target.position)), {
            if (canHurt(target)) {
                // Not even a shield that goes up takes this pose away.
                if (target is Player) target.animation(Animation(UNDER_ROCKS, AnimationPriority.HIGH))
                target.submitAction(CombatDamageAction(damage, this, true))
            }
        }, {})
    }

    /**
     * Walks towards [target] until the next attack is near. A spell that holds him stops him.
     */
    private fun approach(target: Mob) {
        var ticks = 0
        attacker.world.schedule(1) { task ->
            ticks++
            if (ticks > APPROACH_TICKS + 1 || !canHurt(target) || isBeside(attacker, target)) {
                task.cancel()
            } else if (ticks <= APPROACH_TICKS || !isNextToWall()) {
                step(target)
            }
        }
    }

    private fun step(target: Mob) {
        if (attacker.status.isImmobilized() || !attacker.walking.isEmpty) return
        val direction = PursuitAction.nextStep(attacker.position, target.position, 1, false, ::canStep)
        if (direction != Direction.NONE) attacker.walking.addStep(direction)
    }

    private fun canStep(direction: Direction): Boolean =
        attacker.world.collisionManager.traversable(attacker.position, EntityType.NPC, direction, attacker.size(),
                                                    attacker.routeStrategy)

    private fun isNextToWall(): Boolean = Direction.NESW.any { !canStep(it) }
}
