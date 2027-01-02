package game.combat.npcHooks.callisto

import api.combat.magic.CombatSpellHandler
import api.predef.ext.*
import engine.combat.prayer.CombatPrayer
import engine.combat.status.BasicStatusEffect
import engine.combat.status.StatusEffectType
import game.combat.npcHooks.WarnedTiles
import game.combat.npcHooks.callisto.CallistoAttack.Kind
import game.combat.npcHooks.vetion.VetionTiles
import game.obj.crossings.ImportedObjects
import io.luna.game.model.Direction
import io.luna.game.model.EntityState
import io.luna.game.model.EntityType
import io.luna.game.model.LocalGraphic
import io.luna.game.model.LocalProjectile
import io.luna.game.model.Position
import io.luna.game.model.`object`.GameObject
import io.luna.game.model.`object`.ObjectType
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.item.Equipment.EquipmentBonus
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.ExactMovement
import io.luna.game.model.mob.block.Graphic
import io.luna.game.model.mob.combat.CombatSpell
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.attack.MagicCombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs
import java.util.Random
import java.util.WeakHashMap
import java.util.concurrent.ThreadLocalRandom

/**
 * One life of a bear of Callisto's kind, which fights by [stats].
 *
 * It bites a target that it can reach, which also hurts the players next to that one where the area lets it fight them,
 * and throws rocks when it cannot reach its target. Every few attacks it sends an orb that knocks its target back unless
 * Protect from Magic is on, which hurts more the sooner something stops the fall. The [stats] say whether rocks and orb
 * hit others than the target too. At two thirds and at one third of its health it
 * roars, breaks free of any hold and lays bear traps, and from the second roar on it lays new ones with every attack.
 * The first spell that would hold it always does.
 *
 * Everything that happens after a delay hurts nobody who has left the fight meanwhile, see [canHurt].
 *
 * @author cbartram
 */
class CallistoFight(val npc: Npc, val stats: CallistoStats) {

    /**
     * Where a knockback ends, after how many tiles, and whether a trap stops it.
     */
    data class Push(val end: Position, val tiles: Int, val intoTrap: Boolean)

    companion object {

        const val RANGE = 10

        /**
         * The fewest and the most attacks from one orb to the next.
         */
        const val LEAST_ATTACKS_TO_ORB = 8
        const val MOST_ATTACKS_TO_ORB = 12

        const val KNOCKBACK_TILES = 3
        const val KNOCKBACK_DAMAGE = 5
        const val KNOCKBACK_DAMAGE_PER_TILE = 15
        const val KNOCKBACK_STUN_TICKS = 2

        /**
         * Ticks from the landing of an orb to its damage.
         */
        const val KNOCKBACK_HIT_TICKS = 3

        const val TRAP_DAMAGE = 15
        const val TRAP_BIND_TICKS = 3

        /**
         * Ticks for which new traps are shown before they can close.
         */
        const val TRAP_ARM_TICKS = 2
        const val TRAP_LIFE_TICKS = 30

        /**
         * How many traps are laid at once, and how far from the middle of the bear, in tiles.
         */
        const val TRAPS = 5
        const val TRAP_SPREAD = 12

        const val ROAR_TICKS = 6

        private const val BITE_ANIMATION = 10012
        private const val THROW_ANIMATION = 10013
        private const val ORB_ANIMATION = 10014
        private const val ROAR_ANIMATION = 10015

        /**
         * The graphic of a trap that springs up, and the object that lies there afterwards.
         */
        private const val TRAP_SPRINGS_UP = 2343
        private const val TRAP = 47146

        private const val ROCK_THROW = 2349
        private const val ROCK = 2350
        private const val ROCK_IMPACT = 2351

        /**
         * The Wind Blast projectile, and the animation of being thrown by a troll, both of the 377 cache.
         */
        private const val ORB = 133
        private const val THROWN_BACK = 1157

        /**
         * Client cycles, of which a tick has 30, until a rock or an orb leaves the bear, and those that each takes for a
         * tile.
         */
        private const val ROCK_LEAVES_AT = 30
        private const val ROCK_CYCLES = 6
        private const val ORB_LEAVES_AT = 60
        private const val ORB_CYCLES = 12

        private val HOLDS = setOf(CombatSpell.BIND, CombatSpell.SNARE, CombatSpell.ENTANGLE, CombatSpell.ICE_RUSH,
                                  CombatSpell.ICE_BURST, CombatSpell.ICE_BLITZ, CombatSpell.ICE_BARRAGE)

        private val fights = WeakHashMap<Npc, CallistoFight>()

        /**
         * Returns the fight of the current life of [npc].
         */
        fun of(npc: Npc, stats: CallistoStats): CallistoFight =
            fights[npc]?.takeIf { it.life == npc.spawnCount } ?: CallistoFight(npc, stats).also {
                fights[npc] = it
                it.watchDen()
            }

        /**
         * Returns the style that a player best protects from while [npc] fights, which follows from what it does next:
         * magic against an orb, which stops the knockback, melee while it can bite, and ranged against its rocks.
         */
        fun styleOf(npc: Npc): CombatDamageType {
            val fight = fights[npc]?.takeIf { it.life == npc.spawnCount }
            val target = npc.combat.target ?: npc.combat.lastCombatWith
            val reached = target == null ||
                    npc.world.collisionManager.reached(npc, target, CallistoAttack.bitePolicy)
            // The orb flies longer than it takes to bite, and the prayer has to be on when it lands.
            if (fight != null && npc.world.currentTick <= fight.orbLandsAt) return CombatDamageType.MAGIC
            return when (fight?.choose(reached)) {
                Kind.KNOCKBACK -> CombatDamageType.MAGIC
                Kind.MELEE -> CombatDamageType.MELEE
                Kind.RANGED -> CombatDamageType.RANGED
                else -> if (reached) CombatDamageType.MELEE else CombatDamageType.RANGED
            }
        }

        /**
         * Returns the style that [player] best protects from while [npc] fights several at once, which follows from where
         * the player stands: magic if an orb that flies or comes next can hit them, melee if a bite can, and ranged
         * otherwise.
         */
        fun styleAgainst(npc: Npc, player: Player): CombatDamageType {
            val fight = fights[npc]?.takeIf { it.life == npc.spawnCount } ?: return CombatDamageType.RANGED
            fun isBeside(target: Mob?, distance: Int) =
                target != null && (target === player || player.position.isWithinDistance(target.position, distance))
            // Whom the orb flies at can take a step until it lands.
            if (npc.world.currentTick <= fight.orbLandsAt && isBeside(fight.orbTarget, fight.stats.orbSplash + 1)) {
                return CombatDamageType.MAGIC
            }
            val target = npc.combat.target ?: return CombatDamageType.RANGED
            if (!isBeside(target, 1)) return CombatDamageType.RANGED
            return when (fight.choose(fight.bitesNext(target))) {
                Kind.KNOCKBACK -> CombatDamageType.MAGIC
                Kind.RANGED -> CombatDamageType.RANGED
                else -> CombatDamageType.MELEE
            }
        }

        /**
         * Returns the damage of a knockback that moves its target [tiles] tiles.
         */
        fun knockbackDamage(tiles: Int, intoTrap: Boolean): Int =
            if (intoTrap) KNOCKBACK_DAMAGE
            else KNOCKBACK_DAMAGE + KNOCKBACK_DAMAGE_PER_TILE * (KNOCKBACK_TILES - tiles)

        /**
         * Returns where somebody on [start] lands who is knocked towards [direction]. A trap stops the fall on its own
         * tile, or in front of it if [trapsBlock].
         *
         * @param canStep Whether one step can be taken from a tile.
         */
        fun push(start: Position, direction: Direction, canStep: (Position, Direction) -> Boolean,
                 traps: Set<Position>, trapsBlock: Boolean = false): Push {
            var end = start
            for (tiles in 1..KNOCKBACK_TILES) {
                val next = end.translate(1, direction)
                if (!canStep(end, direction) || trapsBlock && next in traps) return Push(end, tiles - 1, false)
                end = next
                if (end in traps) return Push(end, tiles, true)
            }
            return Push(end, KNOCKBACK_TILES, false)
        }
    }

    private val life = npc.spawnCount

    /**
     * How many of its two roars it has made.
     */
    private var roars = 0

    /**
     * Whether the spell that always holds it has been used up.
     */
    private var held = false

    private var untilOrb = attacksToOrb(ThreadLocalRandom.current())

    /**
     * The tick in which the orb that is in the air lands.
     */
    private var orbLandsAt = -1L

    /**
     * Whom that orb flies at.
     */
    private var orbTarget: Mob? = null

    /**
     * A trap on the floor, whose hit belongs to the attack [attack] that laid it.
     */
    private class Trap(val closesAt: Long, val expiresAt: Long, val attack: CombatAttack<*>) {

        /**
         * The object on the floor, once the trap has sprung up.
         */
        var shown: GameObject? = null
    }

    private val traps = HashMap<Position, Trap>()
    private var watching = false

    /**
     * Ends the fight once the bear is dead or has been left alone.
     */
    private fun watchDen() {
        npc.world.schedule(1) { task ->
            if (fights[npc] !== this) {
                task.cancel()
            } else if (!process()) {
                fights.remove(npc)
                task.cancel()
            }
        }
    }

    /**
     * Moves the fight on by a tick. A bear that nobody is left in the den with recovers and forgets who hurt it.
     *
     * @return `false` once the fight is over.
     */
    fun process(): Boolean {
        if (npc.spawnCount != life || !npc.isAlive) return false
        if (npc.world.players.any { it.isAlive && stats.den.contains(it.position) }) return true
        takeAwayTraps()
        npc.health = npc.totalHealth
        npc.combat.damageStack.clear()
        return false
    }

    /**
     * Returns the next attack on [target]. Until the bear is ready to attack it only walks up to its target.
     */
    fun attack(target: Mob): CallistoAttack {
        val kind = if (!npc.combat.isAttackReady) Kind.MELEE
        else choose(npc.world.collisionManager.reached(npc, target, CallistoAttack.bitePolicy))
        return CallistoAttack(this, target, kind)
    }

    /**
     * Whether the bear can bite [target] with its next attack: it reaches the target already, or walks up to it, a tile in
     * each tick, before it is ready to attack.
     */
    private fun bitesNext(target: Mob): Boolean {
        if (npc.world.collisionManager.reached(npc, target, CallistoAttack.bitePolicy)) return true
        if (npc.status.isHeldBySpell()) return false
        return npc.position.computeFootprintDistance(target.position, npc.size(), target.size()) - 1 <= npc.combat.attackDelay
    }

    /**
     * Returns what the bear attacks with, given whether it can reach its target with its teeth.
     */
    fun choose(canReach: Boolean): Kind = when {
        roarsDue() > roars -> Kind.ROAR
        untilOrb <= 0 -> Kind.KNOCKBACK
        canReach -> Kind.MELEE
        else -> Kind.RANGED
    }

    /**
     * Counts an attack of the kind [kind].
     */
    fun count(kind: Kind, random: Random = ThreadLocalRandom.current()) {
        when (kind) {
            Kind.ROAR -> roars = roarsDue()
            Kind.KNOCKBACK -> untilOrb = attacksToOrb(random)
            else -> untilOrb--
        }
    }

    /**
     * Returns how many other attacks come before the next orb.
     */
    private fun attacksToOrb(random: Random): Int =
        LEAST_ATTACKS_TO_ORB - 1 + random.nextInt(MOST_ATTACKS_TO_ORB - LEAST_ATTACKS_TO_ORB + 1)

    /**
     * Whether an attack of the kind [kind], which has been counted, lays traps.
     */
    fun laysTraps(kind: Kind): Boolean = kind == Kind.ROAR || roars == 2

    private fun roarsDue(): Int = when {
        npc.health * 100 <= npc.totalHealth * 33 -> 2
        npc.health * 100 <= npc.totalHealth * 66 -> 1
        else -> 0
    }

    /**
     * Whether [target] can still be hurt: the bear lives the same life, the target is alive in the den, and the rules of
     * the area still let the two fight. A player who takes over the fight ends that.
     */
    fun canHurt(target: Mob): Boolean =
        npc.spawnCount == life && npc.isAlive && npc.state == EntityState.ACTIVE && target.isAlive &&
                target.state == EntityState.ACTIVE && stats.den.contains(target.position) &&
                npc.combat.checkMultiCombat(target)

    /**
     * Rolls a bite on [target].
     */
    fun melee(target: Mob, accuracy: Double? = null): CombatDamage {
        val prays = target is Player && target.combat.prayers.isActive(CombatPrayer.PROTECT_FROM_MELEE)
        val least = if (prays) stats.leastMelee / 2 else stats.leastMelee
        val most = if (prays) stats.mostMelee / 2 else stats.mostMelee
        val request = CombatDamageRequest.builder(npc, target, CombatDamageType.MELEE)
            .setBaseMaxHit(most - least)
            .setFlatBonusDamage(least)
            .ignoreProtectionPrayers()
        if (accuracy != null) request.setBaseAccuracy(accuracy)
        return request.build().resolve()
    }

    /**
     * Rolls a thrown rock on [target].
     */
    fun ranged(target: Mob, accuracy: Double? = null): CombatDamage {
        val request = CombatDamageRequest.builder(npc, target, CombatDamageType.RANGED)
            .setBaseMaxHit(stats.mostRanged)
        if (accuracy != null) request.setBaseAccuracy(accuracy)
        return request.build().resolve()
    }

    /**
     * Carries out [attack], which deals [damage] to [target] if it is a bite or a rock.
     */
    fun perform(attack: CallistoAttack, target: Mob, damage: CombatDamage) {
        val kind = attack.kind
        count(kind)
        when (kind) {
            Kind.MELEE -> bite(attack, target, damage)
            Kind.RANGED -> throwRocks(attack, target, damage)
            Kind.KNOCKBACK -> throwOrb(attack, target)
            Kind.ROAR -> roar(target)
        }
        if (laysTraps(kind)) layTraps(attack)
    }

    private fun animate(id: Int) =
        npc.animation(Animation(ImportedNpcs.animation(id), AnimationPriority.HIGH))

    private fun bite(attack: CallistoAttack, target: Mob, damage: CombatDamage) {
        animate(BITE_ANIMATION)
        // A bite that is out of reach of the rules lands nowhere, also not on those beside its target.
        if (!canHurt(target)) return
        val beside = npc.world.players.filter {
            it !== target && it.position.isWithinDistance(target.position, 1) && canHurt(it)
        }
        hitLater(0, attack, target) { damage }
        beside.forEach { other -> hitLater(0, attack, other) { melee(other) } }
    }

    private fun throwRocks(attack: CallistoAttack, target: Mob, damage: CombatDamage) {
        animate(THROW_ANIMATION)
        npc.graphic(Graphic(ImportedNpcs.graphic(ROCK_THROW)))
        throwRock(attack, target, damage)
        if (stats.throwsAtAll) {
            npc.world.players.filter { it !== target && canHurt(it) }.forEach { throwRock(attack, it, ranged(it)) }
        }
    }

    private fun throwRock(attack: CallistoAttack, target: Mob, damage: CombatDamage) {
        val landsAt = ROCK_LEAVES_AT + ROCK_CYCLES * (centre().computeLongestDistance(target.position) + 1)
        throwAt(target, ImportedNpcs.graphic(ROCK), ROCK_LEAVES_AT, landsAt, 0, 40, 10)
        hitLater(landsAt / 30, attack, target) {
            target.graphic(Graphic(ImportedNpcs.graphic(ROCK_IMPACT)))
            damage
        }
    }

    /**
     * Hurts [target] by what [damage] returns in [ticks] ticks, if it can still be hurt then.
     */
    private fun hitLater(ticks: Int, attack: CallistoAttack, target: Mob, damage: () -> CombatDamage) {
        target.combat.impacts.schedule(ticks, {
            if (canHurt(target)) target.submitAction(CombatDamageAction(damage(), attack, true))
        }, {})
    }

    private fun throwOrb(attack: CallistoAttack, target: Mob) {
        animate(ORB_ANIMATION)
        // The orb is slow, so that there is time to pray.
        val landsAt = ORB_LEAVES_AT + ORB_CYCLES * centre().computeLongestDistance(target.position)
        throwAt(target, ORB, ORB_LEAVES_AT, landsAt, 40, 40, 16)
        orbLandsAt = npc.world.currentTick + landsAt / 30
        orbTarget = target
        if (stats.orbSplash == 0) {
            target.combat.impacts.schedule(landsAt / 30, { if (canHurt(target)) knockBack(attack, target) }, {})
        } else {
            // It also strikes those around a target that dies or leaves before it lands.
            var seenAt = target.position
            var left = landsAt / 30
            npc.world.schedule(1) { task ->
                if (canHurt(target)) seenAt = target.position
                if (--left <= 0) {
                    task.cancel()
                    struckByOrb(seenAt).forEach { knockBack(attack, it) }
                }
            }
        }
    }

    /**
     * Returns whom an orb with a splash hits that lands on [tile].
     */
    fun struckByOrb(tile: Position): List<Player> =
        npc.world.players.filter { it.position.isWithinDistance(tile, stats.orbSplash) && canHurt(it) }

    private fun throwAt(target: Mob, graphic: Int, leavesAt: Int, landsAt: Int, startHeight: Int, endHeight: Int,
                        slope: Int) {
        LocalProjectile.followEntity(npc.context)
            .setSourceEntity(npc)
            .setSourcePosition(centre())
            .setTargetEntity(target)
            .setId(graphic)
            .setTiming(leavesAt, landsAt)
            .setStartHeight(startHeight)
            .setEndHeight(endHeight)
            .setInitialSlope(slope)
            .build()
            .display()
    }

    private fun centre() = npc.position.translate(npc.size() / 2, npc.size() / 2)

    /**
     * Throws a player [target] away from the bear, unless it prays against it.
     */
    private fun knockBack(attack: CallistoAttack, target: Mob) {
        if (target !is Player || target.combat.prayers.isActive(CombatPrayer.PROTECT_FROM_MAGIC)) return
        val start = target.position
        val away = Direction.between(centre(), start).takeUnless { it == Direction.NONE } ?: Direction.SOUTH
        val push = push(start, away, { from, direction ->
            npc.world.collisionManager.traversable(from, EntityType.PLAYER, direction) &&
                    stats.den.contains(from.translate(1, direction))
        }, traps.keys, stats.trapsBlock)
        target.interact(null)
        target.navigator.cancel()
        target.walking.clear()
        target.combat.target = null
        if (push.end != start) {
            target.exactMove(ExactMovement(start, push.end, 0, 30, Direction.between(push.end, start)))
            target.move(push.end)
        }
        target.status.add(BasicStatusEffect(target, StatusEffectType.STUNNED, KNOCKBACK_STUN_TICKS.ticks,
                                            refreshable = true))
        target.animation(Animation(THROWN_BACK, AnimationPriority.HIGH))
        target.sendMessage("The blow sends you flying!")
        hitLater(KNOCKBACK_HIT_TICKS, attack, target) {
            CombatDamageRequest.builder(npc, target, CombatDamageType.MAGIC)
                .setBaseAccuracy(1.0)
                .setBaseMaxHit(0)
                .setFlatBonusDamage(knockbackDamage(push.tiles, push.intoTrap))
                .ignoreProtectionPrayers()
                .build().resolve()
        }
    }

    private fun roar(target: Mob) {
        animate(ROAR_ANIMATION)
        npc.graphic(Graphic(ImportedNpcs.graphic(stats.roarGraphic)))
        npc.status.remove(StatusEffectType.IMMOBILIZED)
        if (target is Player) target.sendMessage("The bear roars, and traps spring up around the den!")
    }

    private fun layTraps(attack: CombatAttack<*>) {
        val middle = centre()
        // Only tiles that can be walked to, since the den's square also has floor behind its walls.
        val free = VetionTiles.floor(stats.den, npc.basePosition).filter {
            it.computeLongestDistance(middle) <= TRAP_SPREAD && !underBear(it) && hasRoom(it)
        }
        val tiles = free.shuffled(ThreadLocalRandom.current()).take(TRAPS)
        setTraps(tiles, attack, npc.world.currentTick)
        WarnedTiles.warn(tiles, 0, npc.world.currentTick, TRAP_LIFE_TICKS)
        springUp(tiles)
        if (!watching) {
            watching = true
            npc.world.schedule(1) { task ->
                if (!closeTraps(npc.world.players, npc.world.currentTick)) {
                    watching = false
                    task.cancel()
                }
            }
        }
    }

    /**
     * Whether no other object lies on [tile] that a trap would take the place of.
     */
    private fun hasRoom(tile: Position): Boolean =
        npc.world.objects.findAll(tile).noneMatch { it.objectType == ObjectType.DEFAULT }

    private fun underBear(tile: Position): Boolean =
        tile.x - npc.position.x in 0 until npc.size() && tile.y - npc.position.y in 0 until npc.size()

    /**
     * Puts traps on [tiles], which [attack] lays in the tick [now].
     */
    fun setTraps(tiles: Collection<Position>, attack: CombatAttack<*>, now: Long) {
        tiles.forEach { tile -> traps.put(tile, Trap(now + TRAP_ARM_TICKS, now + TRAP_LIFE_TICKS, attack))?.let { hide(it) } }
    }

    /**
     * Closes each armed trap on which one of [players] stands that can be hurt, and takes away the old ones. All of
     * them go with the bear.
     *
     * @return `false` once no traps are left.
     */
    fun closeTraps(players: Iterable<Player>, now: Long): Boolean {
        if (npc.spawnCount != life || !npc.isAlive || npc.state != EntityState.ACTIVE) takeAwayTraps()
        traps.values.filter { now >= it.expiresAt }.forEach { hide(it) }
        traps.values.removeIf { now >= it.expiresAt }
        if (traps.isEmpty()) return false
        for (player in players) {
            val trap = traps[player.position] ?: continue
            if (now < trap.closesAt || !canHurt(player)) continue
            traps.remove(player.position)
            hide(trap)
            WarnedTiles.withdraw(listOf(player.position))
            CombatSpellHandler.immobilize(npc, player, TRAP_BIND_TICKS.ticks)
            player.sendMessage("A bear trap snaps shut on your leg!")
            val damage = CombatDamageRequest.builder(npc, player, CombatDamageType.MELEE)
                .setBaseAccuracy(1.0)
                .setBaseMaxHit(TRAP_DAMAGE)
                .ignoreProtectionPrayers()
                .build().resolve()
            player.submitAction(CombatDamageAction(damage, trap.attack, true))
        }
        return traps.isNotEmpty()
    }

    /**
     * Lets the traps on [tiles] spring up. Their graphic plays once, and a tick later the traps themselves lie there.
     */
    private fun springUp(tiles: Collection<Position>) {
        val laid = tiles.associateWith { traps.getValue(it) }
        val graphic = ImportedNpcs.graphic(TRAP_SPRINGS_UP)
        tiles.forEach { LocalGraphic(npc.context, graphic, 0, 0, it, ChunkUpdatableView.globalView()).display() }
        npc.world.scheduleOnce(1) {
            for ((tile, trap) in laid) {
                if (traps[tile] === trap) trap.shown = npc.world.addObject(ImportedObjects.number(TRAP), tile)
            }
        }
    }

    private fun hide(trap: Trap) {
        trap.shown?.let { npc.world.removeObject(it) }
        trap.shown = null
    }

    private fun takeAwayTraps() {
        traps.values.forEach { hide(it) }
        WarnedTiles.withdraw(traps.keys)
        traps.clear()
    }

    /**
     * Returns the damage of the hit [damage] that [source] deals to the bear. The first spell that would hold it, cast
     * by a player with a magic attack bonus above 0 while it is free, always lands.
     */
    fun guaranteeHold(source: CombatAttack<*>?, damage: CombatDamage?): CombatDamage? {
        if (held || source !is MagicCombatAttack<*>) return damage
        val spell = source.getSpellEffect() ?: return damage
        val caster = source.getAttacker() as? Player ?: return damage
        if (spell.spell !in HOLDS) return damage
        if (damage != null && damage.isAccurate) {
            held = true
            return damage
        }
        if (npc.status.isHeldBySpell() || caster.equipment.getBonus(EquipmentBonus.MAGIC_ATTACK) <= 0) return damage
        held = true
        CombatSpellHandler.holdAtCast(caster, npc, spell.spell)
        val request = CombatDamageRequest.builder(caster, npc, CombatDamageType.MAGIC).setBaseAccuracy(1.0)
        if (spell.maxHit < 0) request.disableDamage()
        else request.setBaseMaxHit(caster.combat.magic.getMaxHit(spell))
        return request.build().resolve()
    }
}
