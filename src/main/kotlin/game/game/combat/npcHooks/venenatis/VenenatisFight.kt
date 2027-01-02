package game.combat.npcHooks.venenatis

import api.predef.*
import api.predef.ext.*
import game.combat.npcHooks.CombatCompanion
import game.combat.npcHooks.WarnedTiles
import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.EntityState
import io.luna.game.model.LocalGraphic
import io.luna.game.model.LocalProjectile
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.NpcAggressionProfile
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.combat.CombatAction
import io.luna.game.model.mob.combat.CombatRestriction
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageRequest
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs
import java.util.Random

/**
 * The fight of one of the Venenatis spiders, during one of her lives.
 *
 * She spits eight ranged attacks and then eight magic attacks, over and over, and bites instead whoever stands next to
 * her. The first ranged attack of each round brings spiderlings, and the third magic attack spins a sticky web under a
 * player. After every fourth attack she moves a few tiles.
 *
 * Alone against one player, a bite does not move her round of attacks on. In a [VenenatisStats.group] fight each attack
 * hits everybody near her, some with a bite and the others from afar, and every one of them counts. With more than
 * [MOST_CALM] players in her den she moves sooner, and every move brings spiderlings or a web in turn.
 *
 * She, her spiderlings and her web leave a target alone that singles plus has given to somebody else.
 *
 * @author cbartram
 */
class VenenatisFight(val boss: Npc, val stats: VenenatisStats) {

    enum class Kind(val style: CombatDamageType) {
        MELEE(CombatDamageType.MELEE),
        RANGED(CombatDamageType.RANGED),
        MAGIC(CombatDamageType.MAGIC)
    }

    /**
     * A web that [target] was given, [age] ticks ago, and those who have been [caught] in it.
     */
    private class Web(val target: Player, val centre: Position) {
        val tiles = webTiles(centre)
        var age = 0
        val caught = HashSet<Player>()
    }

    /**
     * A spiderling of this fight, which only fights those whom she fights.
     */
    inner class Spiderling(position: Position) : Npc(boss.context, stats.spiderlingId, position), CombatCompanion,
        CombatRestriction {

        private val bitten = HashSet<Player>()

        override val leader: Mob
            get() = boss

        init {
            respawnTicks = -1
            combat.retreatPolicy = RetreatPolicy.NONE
        }

        override fun canFight(opponent: Mob) = if (stats.group) mayHit(opponent) else opponent === foe

        override fun getAggressionProfile(): NpcAggressionProfile? = null

        /**
         * Remembers that the spiderling bites [player], and returns whether it is the first time.
         */
        fun bitesFirst(player: Player): Boolean = bitten.add(player)
    }

    companion object {

        /**
         * How many attacks of one style follow each other.
         */
        const val STYLE_ATTACKS = 8

        /**
         * Of the magic attacks of a round, this one spins the web.
         */
        const val WEB_MAGIC_ATTACK = 3

        const val ATTACKS_PER_MOVE = 4

        /**
         * The most players in her den whom she fights at her usual pace, and her attacks between two moves among more.
         */
        const val MOST_CALM = 10
        const val CROWDED_ATTACKS_PER_MOVE = 2

        /**
         * How far she spits, in tiles.
         */
        const val REACH = 10

        const val SPIDERLINGS_PER_SUMMON = 2
        const val MOST_SPIDERLINGS = 10

        /**
         * The ticks until the web that she spits lands, and until it has spread and hurts.
         */
        const val WEB_LANDS_AT = 4
        const val WEB_HURTS_AT = 8
        const val WEB_TICKS = 39
        const val WEB_DAMAGE = 3
        const val WEB_PRAYER_DRAIN = 3
        const val WEB_ENERGY_DRAIN = 10.0

        /**
         * How far the web reaches from its middle, which makes it 7 tiles wide and 5 deep.
         */
        private const val WEB_REACH_X = 3
        private const val WEB_REACH_Y = 2

        /**
         * Ticks between two showings of the web, which lasts that long.
         */
        private const val WEB_SHOWN_TICKS = 2

        private const val LEAST_STEP = 2
        private const val MOST_STEP = 4
        private const val MOVE_TICKS = 6
        private const val STEP_TRIES = 20
        private const val SPAWN_REACH = 2

        private const val WEB_SPIT = 2360
        private const val WEB_STRANDS = 2361

        private val fights = HashMap<Npc, VenenatisFight>()

        /**
         * Returns the fight of the life that [boss] is in, and starts it if needed.
         */
        fun of(boss: Npc, stats: VenenatisStats): VenenatisFight {
            fights[boss]?.let {
                if (!it.isOver()) return it
                it.removeSpiderlings()
            }
            val fight = VenenatisFight(boss, stats)
            fights[boss] = fight
            boss.world.schedule(1) { task ->
                if (fights[boss] !== fight) {
                    task.cancel()
                } else if (!fight.process()) {
                    fights.remove(boss)
                    task.cancel()
                }
            }
            return fight
        }

        /**
         * Returns the style that [boss] attacks with next from afar.
         */
        fun styleOf(boss: Npc): CombatDamageType =
            fights[boss]?.let { styleAt(it.spat).style } ?: CombatDamageType.RANGED

        /**
         * Returns the style that [boss] attacks [target] with next, which depends on where the target stands.
         */
        fun styleAgainst(boss: Npc, target: Mob): CombatDamageType =
            if (isBeside(boss, target)) CombatDamageType.MELEE else styleOf(boss)

        private fun isBeside(boss: Npc, target: Mob) = distance(boss, target) == 1

        private fun distance(boss: Npc, target: Mob) =
            boss.position.computeFootprintDistance(target.position, boss.size(), target.size())

        /**
         * Returns how many attacks she makes between two moves while [players] are in her den.
         */
        fun attacksPerMove(players: Int) = if (players > MOST_CALM) CROWDED_ATTACKS_PER_MOVE else ATTACKS_PER_MOVE

        /**
         * Returns the style of the attack from afar that follows [spat] others.
         */
        fun styleAt(spat: Int) = if (spat % (STYLE_ATTACKS * 2) < STYLE_ATTACKS) Kind.RANGED else Kind.MAGIC

        fun summonsAt(spat: Int) = spat % (STYLE_ATTACKS * 2) == 0

        fun websAt(spat: Int) = spat % (STYLE_ATTACKS * 2) == STYLE_ATTACKS + WEB_MAGIC_ATTACK - 1

        /**
         * Returns how many spiderlings a summon adds to [living] ones.
         */
        fun summonCount(living: Int) = (MOST_SPIDERLINGS - living).coerceIn(0, SPIDERLINGS_PER_SUMMON)

        fun webTiles(centre: Position): Set<Position> =
            (-WEB_REACH_X..WEB_REACH_X).flatMapTo(HashSet()) { x ->
                (-WEB_REACH_Y..WEB_REACH_Y).map { y -> centre.translate(x, y) }
            }

        /**
         * Whether a web that was spun [age] ticks ago hurts those who stand in it.
         */
        fun webHurts(age: Int) = age >= WEB_HURTS_AT && age < WEB_HURTS_AT + WEB_TICKS

        fun drainPrayer(player: Player, points: Int) {
            val prayer = player.skill(Skill.PRAYER)
            prayer.level = (prayer.level - points).coerceAtLeast(0)
            if (prayer.level == 0) player.combat.prayers.deactivateAll()
        }

        /**
         * Takes the prayer and run energy of one tick in a web.
         */
        fun drainInWeb(player: Player) {
            drainPrayer(player, WEB_PRAYER_DRAIN)
            player.increaseRunEnergy(-WEB_ENERGY_DRAIN)
        }

        /**
         * Whether [boss] or anything of hers may still hurt [target], which has to be in [den] and must not have been
         * taken over by somebody else.
         */
        fun mayHit(boss: Npc, target: Mob?, den: Area): Boolean =
            target is Player && boss.isAlive && boss.state == EntityState.ACTIVE && target.isAlive &&
                    target.state == EntityState.ACTIVE && den.contains(target.position) &&
                    boss.combat.checkMultiCombat(target)
    }

    private val life = boss.spawnCount
    private val spiderlings = ArrayList<Spiderling>()
    private val webs = ArrayList<Web>()
    private var spat = 0
    private var attacksSinceMove = 0

    /**
     * How many living players are in her den.
     */
    private var players = 0
    private var websNext = false
    private var destination: Position? = null
    private var moving = 0

    /**
     * The player that she attacked last.
     */
    var foe: Player? = null
        private set

    fun livingSpiderlings() = spiderlings.count { it.isAlive }

    fun mayHit(target: Mob?) = !isOver() && mayHit(boss, target, stats.den)

    /**
     * Returns what she attacks [target] with next.
     */
    fun choose(target: Mob): Kind = if (isBeside(boss, target)) Kind.MELEE else styleAt(spat)

    /**
     * Returns everybody whom her attack on [target] hits, with [target] first.
     */
    fun victims(target: Mob): List<Mob> =
        if (!stats.group) listOf(target)
        else listOf(target) + foes().filter { it !== target && distance(boss, it) <= REACH }

    /**
     * Returns the players in her den whom she may hurt.
     */
    private fun foes(): List<Player> = boss.world.players.filter { mayHit(it) }

    /**
     * Counts an attack of the kind [kind] on [target], and does what comes with it.
     */
    fun onAttack(kind: Kind, target: Mob) {
        foe = target as? Player
        val crowded = stats.group && players > MOST_CALM
        if (stats.group || kind != Kind.MELEE) {
            if (if (crowded) spat == 0 else summonsAt(spat)) summon()
            if (!crowded && websAt(spat)) spinAtSomebody()
            spat++
        }
        if (++attacksSinceMove >= attacksPerMove(if (crowded) players else 1)) {
            attacksSinceMove = 0
            startMoving()
            if (crowded) {
                if (websNext) spinAtSomebody() else summon()
                websNext = !websNext
            }
        }
    }


    /**
     * Moves the fight on by a tick.
     *
     * @return `false` once it is over.
     */
    fun process(): Boolean {
        if (isOver() || !boss.isAlive) {
            removeSpiderlings()
            return false
        }
        players = boss.world.players.count { it.isAlive && stats.den.contains(it.position) }
        if (players == 0) {
            removeSpiderlings()
            boss.health = boss.totalHealth
            boss.combat.damageStack.clear()
            return false
        }
        move()
        processWebs()
        processSpiderlings()
        return true
    }

    private fun isOver() = boss.index == -1 || boss.spawnCount != life

    private fun removeSpiderlings() {
        spiderlings.forEach { if (it.state == EntityState.ACTIVE) boss.world.removeNpc(it) }
        spiderlings.clear()
    }

    private fun summon() {
        spiderlings.removeIf { !it.isAlive || it.state != EntityState.ACTIVE }
        val size = boss.size()
        val around = (-SPAWN_REACH until size + SPAWN_REACH).flatMap { x ->
            (-SPAWN_REACH until size + SPAWN_REACH)
                .filter { y -> x !in 0 until size || y !in 0 until size }
                .map { y -> boss.position.translate(x, y) }
        }.filter { isFloor(it) }.shuffled()
        for (tile in around.take(summonCount(spiderlings.size))) {
            val spiderling = Spiderling(tile)
            if (boss.world.npcs.add(spiderling)) spiderlings += spiderling
        }
    }

    private fun processSpiderlings() {
        for (spiderling in spiderlings) {
            if (!spiderling.isAlive || spiderling.state != EntityState.ACTIVE) continue
            val prey = spiderling.combat.target
            val target = if (!stats.group) foe else if (mayHit(prey)) prey else foes().randomOrNull()
            if (target == null || !mayHit(target)) continue
            if (prey == target && spiderling.actions.contains(CombatAction::class)) continue
            spiderling.combat.attack(target)
        }
    }

    private fun isFloor(tile: Position) =
        stats.arena.contains(tile) && !boss.world.collisionManager.isBlocked(tile, true)

    private fun startMoving() {
        val random: Random = rand()
        destination = (1..STEP_TRIES).asSequence().map {
            fun step() = (LEAST_STEP + random.nextInt(MOST_STEP - LEAST_STEP + 1)) * (random.nextInt(3) - 1)
            boss.position.translate(step(), step())
        }.firstOrNull { place ->
            place != boss.position && (0 until boss.size()).all { x ->
                (0 until boss.size()).all { y -> isFloor(place.translate(x, y)) }
            }
        }
        moving = 0
    }

    /**
     * Walks to where she is going, during which she does not attack.
     */
    private fun move() {
        val place = destination ?: return
        if (boss.position == place || moving++ >= MOVE_TICKS) {
            destination = null
            boss.navigator.cancel()
            boss.walking.clear()
            return
        }
        boss.interact(null)
        if (boss.combat.attackDelay < 2) boss.combat.attackDelay = 2
        if (!boss.navigator.isActive && boss.walking.isEmpty) {
            boss.navigator.navigate(place, false)
        }
    }

    /**
     * Spins a web under the player whom she fights, or under any of them in a group fight.
     */
    private fun spinAtSomebody() {
        val target = if (stats.group) foes().randomOrNull() else foe
        target?.let { spin(it) }
    }

    private fun spin(target: Player) {
        val spun = Web(target, target.position)
        webs += spun
        LocalProjectile.followPath(boss.context)
            .setSourcePosition(boss.position.translate(2, 2))
            .setTargetPosition(spun.centre)
            .setId(ImportedNpcs.graphic(WEB_SPIT))
            .setTiming(0, WEB_LANDS_AT * 30)
            .setStartHeight(37)
            .setEndHeight(0)
            .setInitialSlope(30)
            .build()
            .display()
        WarnedTiles.warn(spun.tiles, 0, boss.world.currentTick, WEB_HURTS_AT)
    }

    private fun processWebs() {
        webs.forEach { it.age++ }
        webs.removeIf { it.age >= WEB_HURTS_AT + WEB_TICKS }
        // Webs that overlap hurt somebody in both of them once.
        val hurt = HashSet<Player>()
        webs.forEach { processWeb(it, hurt) }
    }

    private fun processWeb(spun: Web, hurt: MutableSet<Player>) {
        val age = spun.age
        if (age >= WEB_LANDS_AT && (age - WEB_LANDS_AT) % WEB_SHOWN_TICKS == 0) {
            val strands = ImportedNpcs.graphic(WEB_STRANDS)
            spun.tiles.forEach {
                LocalGraphic(boss.context, strands, 0, 0, it, ChunkUpdatableView.globalView()).display()
            }
        }
        if (!webHurts(age)) return
        // A warning for the next tick alone would be over before bots look for it.
        WarnedTiles.warn(spun.tiles, 0, boss.world.currentTick, 2)
        for (target in if (stats.group) foes() else listOf(spun.target)) {
            if (target.position in spun.tiles && mayHit(target) && hurt.add(target)) sap(target, spun)
        }
    }

    /**
     * Hurts [target], who stands in the web [spun].
     */
    private fun sap(target: Player, spun: Web) {
        if (spun.caught.add(target)) target.sendMessage("The sticky web saps your prayer and your legs!")
        val damage = CombatDamageRequest.builder(boss, target, CombatDamageType.MAGIC)
            .setBaseAccuracy(1.0)
            .setBaseMaxHit(0)
            .setFlatBonusDamage(WEB_DAMAGE)
            .ignoreProtectionPrayers()
            .build().resolve()
        target.submitAction(CombatDamageAction(damage, VenenatisHazard(boss, target), true))
        drainInWeb(target)
    }
}
