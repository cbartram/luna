package game.combat.npcHooks.crazyArchaeologist

import api.predef.ext.scheduleOnce
import game.combat.npcHooks.WarnedTiles
import game.player.Sound
import io.luna.game.model.EntityState
import io.luna.game.model.LocalGraphic
import io.luna.game.model.LocalProjectile
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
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
import java.util.Random
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.abs

/**
 * One attack of the Crazy archaeologist on [target].
 *
 * He throws books from afar and punches whoever stands beside him. His special attack throws three books that explode
 * where they land and hurt whoever is within a tile. One of them sends out two more. Nobody is hurt who left in time,
 * and books that explode together hurt a player once.
 *
 * @author cbartram
 */
class CrazyArchaeologistAttack(npc: Npc, target: Mob, val kind: Kind) :
    CombatAttack<Npc>(npc, target, if (kind == Kind.PUNCH) InteractionPolicy.STANDARD_SIZE else FROM_AFAR,
                      npc.combatDef().attackSpeed) {

    enum class Kind { BOOK, PUNCH, BOOK_RAIN;

        companion object {

            /**
             * Returns what [npc] attacks [target] with next.
             */
            fun choose(npc: Npc, target: Mob, random: Random): Kind = when {
                random.nextInt(RAIN_CHANCE) == 0 -> BOOK_RAIN
                isBeside(npc.position, target.position) && random.nextBoolean() -> PUNCH
                else -> BOOK
            }
        }
    }

    companion object {

        val CRAZY_ARCHAEOLOGIST = ImportedNpcs.npc(6618)

        /**
         * One of so many attacks is the special attack.
         */
        const val RAIN_CHANCE = 6

        const val RAIN_MAX_HIT = 24

        /**
         * Ticks until the first books explode, and from then until the two that follow do.
         */
        const val RAIN_TICKS = 4
        const val BOUNCE_TICKS = 2

        /**
         * How far around a book its explosion hurts, in tiles.
         */
        const val EXPLOSION_REACH = 1

        private const val BOOK_TICKS = 2

        /**
         * Client cycles, of which a tick has 30, until a book leaves his hand.
         */
        private const val LEAVES_AT = 25

        private const val PUNCH_ANIMATION = 422
        private const val EXPLOSION = 157

        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, 7)
        private val THROW = ImportedNpcs.animation(3353)
        private val BOOK = ImportedNpcs.graphic(1259)
        private val RAIN_BOOK = ImportedNpcs.graphic(1260)

        private val SHOUTS = listOf("You belong in a museum!", "I'm Bellock - respect me!", "Get off my site!",
                                    "These ruins are mine!", "Taste my knowledge!",
                                    "No-one messes with Bellock's dig!")
        private const val RAIN_SHOUT = "Rain of knowledge!"

        /**
         * Whether a punch reaches from [from] to [to], which it does not diagonally.
         */
        fun isBeside(from: Position, to: Position) = abs(from.x - to.x) + abs(from.y - to.y) == 1

        /**
         * The style in which [npc] is more likely to hurt whoever he fights: his punches hit more often than his books,
         * and he only punches who stands beside him.
         */
        fun style(npc: Npc): CombatDamageType {
            val target = npc.combat.target
            return if (target != null && isBeside(npc.position, target.position)) CombatDamageType.MELEE
                else CombatDamageType.RANGED
        }

        /**
         * Returns [amount] different tiles within two tiles of [centre], without [centre] itself.
         */
        fun tilesAround(centre: Position, amount: Int, random: Random): List<Position> =
            (-2..2).flatMap { x -> (-2..2).map { y -> centre.translate(x, y) } }
                .filter { it != centre }.shuffled(random).take(amount)
    }

    /**
     * Which of his lives this attack belongs to.
     */
    private val life = npc.spawnCount

    override fun calculateDamage(other: Mob): CombatDamage = when (kind) {
        Kind.BOOK -> roll(other, CombatDamageType.RANGED)
        Kind.PUNCH -> roll(other, CombatDamageType.MELEE)
        Kind.BOOK_RAIN -> CombatDamageRequest.zero(attacker, other).resolve()
    }

    override fun getNpcAttackSound() = if (kind == Kind.PUNCH) Sound.NO_SOUND.id else Sound.THROW.id

    override fun attack() {
        attacker.animation(Animation(if (kind == Kind.PUNCH) PUNCH_ANIMATION else THROW, AnimationPriority.HIGH))
        when (kind) {
            Kind.PUNCH -> landIn(1)
            Kind.BOOK -> {
                attacker.speak(SHOUTS.random())
                LocalProjectile.followEntity(attacker.context)
                    .setSourceEntity(attacker)
                    .setSourcePosition(attacker.position)
                    .setTargetEntity(victim)
                    .setId(BOOK)
                    .setTiming(LEAVES_AT, BOOK_TICKS * 30)
                    .setStartHeight(40)
                    .setEndHeight(31)
                    .setInitialSlope(16)
                    .build()
                    .display()
                landIn(BOOK_TICKS)
            }
            Kind.BOOK_RAIN -> {
                attacker.speak(RAIN_SHOUT)
                val target = victim.position
                val tiles = listOf(target) + tilesAround(target, 2, ThreadLocalRandom.current())
                tiles.forEach { throwBook(attacker.position, it, LEAVES_AT, RAIN_TICKS) }
                warn(tiles, RAIN_TICKS)
                attacker.world.scheduleOnce(RAIN_TICKS) {
                    if (isFighting()) {
                        explode(tiles)
                        bounce(tiles.random())
                    }
                }
            }
        }
    }

    /**
     * Sends two more books from the tile [from], where one just exploded.
     */
    private fun bounce(from: Position) {
        val tiles = tilesAround(from, 2, ThreadLocalRandom.current())
        tiles.forEach { throwBook(from, it, 0, BOUNCE_TICKS) }
        warn(tiles, BOUNCE_TICKS)
        attacker.world.scheduleOnce(BOUNCE_TICKS) {
            if (isFighting()) explode(tiles)
        }
    }

    private fun warn(tiles: List<Position>, ticks: Int) =
        WarnedTiles.warn(tiles, EXPLOSION_REACH, attacker.world.currentTick, ticks)

    private fun throwBook(from: Position, to: Position, leavesAt: Int, ticks: Int) {
        LocalProjectile.followPath(attacker.context)
            .setSourcePosition(from)
            .setTargetPosition(to)
            .setId(RAIN_BOOK)
            .setTiming(leavesAt, ticks * 30)
            .setStartHeight(40)
            .setEndHeight(0)
            .setInitialSlope(40)
            .build()
            .display()
    }

    /**
     * Shows explosions on [tiles] and hurts his target once if it is within a tile of any, whatever it prays. Others
     * are only hurt where several can fight at once.
     */
    private fun explode(tiles: List<Position>) {
        for (tile in tiles) {
            LocalGraphic(attacker.context, EXPLOSION, 0, 0, tile, ChunkUpdatableView.globalView()).display()
        }
        tiles.flatMap { tile -> attacker.world.locator.findPlayers(tile, EXPLOSION_REACH) { mayHurt(it) } }.distinct().forEach {
            val damage = CombatDamageRequest.builder(attacker, it, CombatDamageType.RANGED)
                .setBaseAccuracy(1.0)
                .setBaseMaxHit(RAIN_MAX_HIT)
                .ignoreProtectionPrayers()
                .build().resolve()
            it.submitAction(CombatDamageAction(damage, this, true))
        }
    }

    private fun mayHurt(player: Player) = player.isAlive && player.state == EntityState.ACTIVE &&
            (player == victim || attacker.combat.checkMultiCombat(player))

    /**
     * Whether he still lives the life in which he threw the books.
     */
    private fun isFighting() =
        attacker.isAlive && attacker.state == EntityState.ACTIVE && attacker.spawnCount == life

    private fun landIn(ticks: Int) {
        val damage = nextDamage
        victim.combat.impacts.schedule(ticks, {
            if (isFighting()) victim.submitAction(CombatDamageAction(damage, this, true))
        }, {})
    }

    private fun roll(other: Mob, type: CombatDamageType): CombatDamage =
        CombatDamageRequest.builder(attacker, other, type).setBaseMaxHit(attacker.combatDef().maximumHit)
            .build().resolve()
}
