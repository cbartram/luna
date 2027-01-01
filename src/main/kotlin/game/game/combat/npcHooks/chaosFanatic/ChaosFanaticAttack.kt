package game.combat.npcHooks.chaosFanatic

import api.predef.ext.scheduleOnce
import game.combat.npcHooks.WarnedTiles
import game.player.Sound
import io.luna.game.model.EntityState
import io.luna.game.model.LocalGraphic
import io.luna.game.model.LocalProjectile
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.Equipment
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
import java.util.WeakHashMap
import java.util.concurrent.ThreadLocalRandom

/**
 * One attack of the Chaos Fanatic on [target].
 *
 * He throws red magic that Protect from Magic blocks. Now and then he disarms his target, which needs room in its
 * inventory for that, or throws three green orbs that explode on the ground. One of them lands where the target stood,
 * and each hurts the target only if it stands on that tile. After the orbs he has to gather strength for a while.
 *
 * @author cbartram
 */
class ChaosFanaticAttack(npc: Npc, target: Mob, val kind: Kind) :
    CombatAttack<Npc>(npc, target, FROM_AFAR, npc.combatDef().attackSpeed) {

    enum class Kind { BOLT, EXPLOSION, DISARM }

    /**
     * How many attacks he has left in the life [life] before he can use his special ones again.
     */
    private class Recharge(val life: Int, var attacks: Int)

    companion object {

        val CHAOS_FANATIC = ImportedNpcs.npc(6619)

        /**
         * Of so many attacks, this many are explosions and this many disarm.
         */
        const val ROLLS = 15
        const val EXPLOSIONS = 4
        const val DISARMS = 1

        /**
         * How many standard attacks follow an explosion.
         */
        const val RECHARGE_ATTACKS = 12

        const val EXPLOSION_MAX_HIT = 31

        /**
         * Ticks until the orbs explode.
         */
        const val EXPLOSION_TICKS = 5

        /**
         * How far from the target the other orbs land, in tiles.
         */
        const val EXPLOSION_SPREAD = 3
        private const val ORBS = 3

        /**
         * Client cycles, of which a tick has 30, until something leaves his hand.
         */
        private const val LEAVES_AT = 41
        private const val DISARM_TICKS = 3

        private const val BOLT = 554
        private const val BOLT_IMPACT = 305
        private const val ORB = 551
        private const val CENTRE_EXPLOSION = 552
        private const val OUTER_EXPLOSION = 157
        private const val IMPACT_HEIGHT = 75

        private val FROM_AFAR = InteractionPolicy(InteractionType.LINE_OF_SIGHT, 7)
        private val CAST = ImportedNpcs.animation(811)

        private val SHOUTS = listOf("BURN!", "WEUGH!", "Devilish Oxen Roll!!", "All your wilderness are belong to them!",
                                    "AhehHeheuhHhahueHuUEehEahAH!",
                                    "I shall call him squidgy and he shall be my squidgy!!")

        private val recharges = WeakHashMap<Npc, Recharge>()

        /**
         * Returns what [npc] attacks with next.
         */
        fun choose(npc: Npc, random: Random): Kind {
            if (isRecharging(npc)) return Kind.BOLT
            val roll = random.nextInt(ROLLS)
            return when {
                roll < EXPLOSIONS -> Kind.EXPLOSION
                roll < EXPLOSIONS + DISARMS -> Kind.DISARM
                else -> Kind.BOLT
            }
        }

        /**
         * Counts an attack of the kind [kind] that [npc] makes.
         */
        fun count(npc: Npc, kind: Kind) {
            if (kind == Kind.EXPLOSION) recharges[npc] = Recharge(npc.spawnCount, RECHARGE_ATTACKS)
            else if (isRecharging(npc)) recharges.getValue(npc).attacks--
        }

        private fun isRecharging(npc: Npc) = recharges[npc]?.let { it.life == npc.spawnCount && it.attacks > 0 } == true

        /**
         * Returns where the orbs land that are thrown at [target]: on that tile, and at random ones around it, which
         * can be the same.
         */
        fun landingTiles(target: Position, random: Random): List<Position> {
            fun offset() = random.nextInt(EXPLOSION_SPREAD * 2 + 1) - EXPLOSION_SPREAD
            return listOf(target) + List(ORBS - 1) { target.translate(offset(), offset()) }
        }

        /**
         * Returns the client cycle in which the red magic reaches a target that is [distance] tiles away.
         */
        fun boltLandsAt(distance: Int): Int = LEAVES_AT + 10 + 5 * distance

        /**
         * Takes the weapon out of the hands of [player], or any other piece of one without a weapon. It goes into the
         * inventory and stays on if there is no room.
         */
        fun disarm(player: Player, random: Random): Boolean {
            val worn = (0 until player.equipment.capacity()).filter { player.equipment[it] != null }
            if (worn.isEmpty()) return false
            val slot = if (Equipment.WEAPON in worn) Equipment.WEAPON else worn[random.nextInt(worn.size)]
            if (!player.equipment.unequip(slot)) return false
            player.sendMessage("You have been disarmed!")
            return true
        }
    }

    /**
     * Which of his lives this attack belongs to.
     */
    private val life = npc.spawnCount

    override fun calculateDamage(other: Mob): CombatDamage =
        if (kind != Kind.BOLT) CombatDamageRequest.zero(attacker, other).resolve()
        else CombatDamageRequest.builder(attacker, other, CombatDamageType.MAGIC)
            .setBaseMaxHit(attacker.combatDef().maximumHit).build().resolve()

    override fun getNpcAttackSound() = Sound.THROWN.id

    override fun attack() {
        count(attacker, kind)
        attacker.animation(Animation(CAST, AnimationPriority.HIGH))
        if (kind != Kind.EXPLOSION) attacker.speak(SHOUTS.random())
        when (kind) {
            Kind.BOLT -> throwBolt()
            Kind.DISARM -> throwDisarm()
            Kind.EXPLOSION -> throwOrbs()
        }
    }

    private fun throwBolt() {
        val target = victim
        val landsAt = boltLandsAt(attacker.position.computeLongestDistance(target.position))
        throwAt(target, BOLT, landsAt)
        val damage = nextDamage
        target.combat.impacts.schedule((landsAt + 29) / 30, {
            if (isFighting() && target.isAlive) {
                val hits = damage.amount.isPresent
                if (hits) target.graphic(Graphic(BOLT_IMPACT, IMPACT_HEIGHT, 0))
                // A cast that misses shows a 0, as for other NPC magic.
                val shown = if (hits) damage
                    else CombatDamageRequest.zero(attacker, target, CombatDamageType.MAGIC).resolve()
                target.submitAction(CombatDamageAction(shown, this, true))
            }
        }, {})
    }

    private fun throwDisarm() {
        val target = victim as? Player ?: return
        throwAt(target, ORB, DISARM_TICKS * 30)
        target.combat.impacts.schedule(DISARM_TICKS, {
            if (isFighting() && target.isAlive) disarm(target, ThreadLocalRandom.current())
        }, {})
    }

    private fun throwOrbs() {
        val tiles = landingTiles(victim.position, ThreadLocalRandom.current())
        WarnedTiles.warn(tiles, 0, attacker.world.currentTick, EXPLOSION_TICKS)
        for (tile in tiles) {
            LocalProjectile.followPath(attacker.context)
                .setSourcePosition(attacker.position)
                .setTargetPosition(tile)
                .setId(ORB)
                .setTiming(LEAVES_AT, EXPLOSION_TICKS * 30)
                .setStartHeight(41)
                .setEndHeight(2)
                .setInitialSlope(40)
                .build()
                .display()
        }
        attacker.world.scheduleOnce(EXPLOSION_TICKS) {
            if (isFighting()) explode(tiles)
        }
    }

    private fun throwAt(target: Mob, graphic: Int, landsAt: Int) {
        LocalProjectile.followEntity(attacker.context)
            .setSourceEntity(attacker)
            .setSourcePosition(attacker.position)
            .setTargetEntity(target)
            .setId(graphic)
            .setTiming(LEAVES_AT, landsAt)
            .setStartHeight(41)
            .setEndHeight(36)
            .setInitialSlope(16)
            .build()
            .display()
    }

    /**
     * Shows the explosions on [tiles] and hurts his target for each one on its tile, whatever it prays. Nobody else is
     * hurt.
     */
    private fun explode(tiles: List<Position>) {
        val target = victim
        tiles.forEachIndexed { index, tile ->
            LocalGraphic(attacker.context, if (index == 0) CENTRE_EXPLOSION else OUTER_EXPLOSION, 0, 0, tile,
                         ChunkUpdatableView.globalView()).display()
        }
        if (target !is Player || !target.isAlive || target.state != EntityState.ACTIVE) return
        if (target.position.isWithinDistance(tiles[0], Position.VIEWING_DISTANCE)) {
            target.playSound(Sound.CHINCHOMPA_EXPLODE)
        }
        repeat(tiles.count { it == target.position }) {
            val damage = CombatDamageRequest.builder(attacker, target, CombatDamageType.MAGIC)
                .setBaseAccuracy(1.0)
                .setBaseMaxHit(EXPLOSION_MAX_HIT)
                .ignoreProtectionPrayers()
                .build().resolve()
            target.submitAction(CombatDamageAction(damage, this, true))
        }
    }

    /**
     * Whether he still lives the life in which he made this attack.
     */
    private fun isFighting() =
        attacker.isAlive && attacker.state == EntityState.ACTIVE && attacker.spawnCount == life
}
