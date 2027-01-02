package game.combat.npcHooks.zulrah

import api.predef.*
import api.predef.ext.*
import engine.combat.status.StatusEffectType
import engine.combat.status.BasicStatusEffect
import game.combat.npcHooks.WarnedTiles
import io.luna.game.model.EntityState
import io.luna.game.model.LocalProjectile
import io.luna.game.model.Position
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.Hit.HitType
import io.luna.game.model.mob.combat.attack.CombatAttack
import io.luna.game.model.mob.combat.damage.CombatDamage
import io.luna.game.model.mob.combat.damage.CombatDamageAction
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.mob.interact.InteractionType
import io.luna.game.model.`object`.GameObject
import io.luna.util.parser.impl.ImportedNpcs
import game.obj.crossings.ImportedObjects
import game.player.Sound
import java.util.Random

/**
 * The fight of [foe] against Zulrah in a copy of the shrine, from the moment she rises until one of them is gone.
 *
 * She follows one of the four [rotations][ZulrahRotation]: she comes up somewhere around the shrine in one of her forms,
 * does what the phase says, and dives. All of it runs on one timer, so she has no combat of her own that could chase or
 * retaliate.
 *
 * @property foe The player who fights her. Nobody else can.
 * @property place Finds the tile of the copy for one of the real map.
 * @property random Decides the rotation and everything else that is not fixed.
 * @param firstRotation The first rotation, or `null` to leave it to chance as in every ordinary fight.
 * @property onKill Called once she is dead and her loot lies on the shrine.
 * @author cbartram
 */
class ZulrahFight(val foe: Player,
                  private val place: (Position) -> Position = { it },
                  private val random: Random = Random(),
                  firstRotation: ZulrahRotation? = null,
                  private val onKill: (ZulrahFight) -> Unit = {}) {

    companion object {

        /**
         * The most damage that one hit does to her. What would do more does something from [LEAST_CAPPED_HIT] up to it.
         */
        const val MOST_HIT = 50
        const val LEAST_CAPPED_HIT = 45

        /**
         * Ticks between two attacks or orbs.
         */
        const val ATTACK_TICKS = 3

        /**
         * Ticks until the tail comes down, and until she does the next thing after she began to stare.
         */
        const val TAIL_HITS_AFTER = 5
        const val TAIL_TICKS = 8

        /**
         * The damage of the tail, how far from its tile it still hits, and for how long it stuns.
         */
        const val TAIL_LEAST = 20
        const val TAIL_MOST = 30
        const val TAIL_REACH = 1
        const val TAIL_STUN_TICKS = 5

        /**
         * Ticks that she needs to appear at the start, to dive, and to come up again. The client drops an attack that
         * begins while she still comes up, because that animation has the higher priority.
         */
        const val APPEAR_TICKS = 4
        const val DIVE_TICKS = 3
        const val RISE_TICKS = 3

        /**
         * Ticks until she dives behind her last orb, which is less than the orb flies.
         */
        const val LAST_ORB_TICKS = 2
        const val ORB_TICKS = 4

        /**
         * How long a venom cloud stays, and the most damage that it does in a tick.
         */
        const val CLOUD_TICKS = 30
        const val CLOUD_MOST = 4

        /**
         * One of this many attacks of the turquoise form is a ranged one, and never more than [MOST_RANGED] in a row.
         */
        const val RANGED_ONE_IN = 4
        const val MOST_RANGED = 5

        /**
         * After the first rotation, one of this many phases is another one than the rotation says, and one of this many
         * green phases mixes both styles as she likes.
         */
        const val ODD_PHASE_ONE_IN = 10

        /**
         * Ticks after her death until her loot is there.
         */
        const val LOOT_TICKS = 6

        private const val SHOOTS = 5069
        private const val APPEARS = 5071
        private const val DIVES = 5072
        private const val RISES = 5073
        private const val TAIL_LEFT = 5806
        private const val TAIL_RIGHT = 5807

        private const val CLOUD_ORBS = 1045
        private const val EGG = 1047
        private const val CLOUD = 11700

        private val SIGHT = InteractionPolicy(InteractionType.LINE_OF_SIGHT, Position.VIEWING_DISTANCE)

        /**
         * What is left of a hit of [amount] on her.
         */
        fun cap(amount: Int, random: Random): Int =
            if (amount > MOST_HIT) LEAST_CAPPED_HIT + random.nextInt(MOST_HIT - LEAST_CAPPED_HIT + 1) else amount

        /**
         * Whether the tail that came down on [target] hits somebody at [position].
         */
        fun tailHits(target: Position, position: Position): Boolean =
            target.z == position.z && target.computeLongestDistance(position) <= TAIL_REACH
    }

    /**
     * What she is doing.
     */
    enum class Stage { APPEARING, ACTING, DIVING }

    private class Cloud(val tile: Position, val shown: GameObject, var ticks: Int)
    private class Orb(var ticks: Int, val land: () -> Unit)
    private class HeldHit(val damage: CombatDamage, val source: CombatAttack<*>)

    /**
     * Zulrah, who keeps her hitpoints through all forms.
     */
    val boss: Zulrah = Zulrah(this, place(ZulrahPlace.MIDDLE.tile))

    /**
     * The rotation that she follows, and how many she finished.
     */
    var rotation: ZulrahRotation = firstRotation ?: pickRotation()
        private set
    var finishedRotations = 0
        private set

    /**
     * The phase that she is in, which is the one at [phaseIndex] of the rotation, except for the odd ones of a long fight.
     */
    var phase: ZulrahPhase = rotation.phases.first()
        private set
    var phaseIndex = 0
        private set

    var stage = Stage.APPEARING
        private set

    /**
     * Whether she is under water, where nothing hits her.
     */
    val isSubmerged: Boolean
        get() = stage == Stage.DIVING

    /**
     * Whether the fight is over, for whatever reason.
     */
    var isOver = false
        private set

    val livingSnakelings: List<Snakeling>
        get() = snakelings.filter { it.isAlive && it.state == EntityState.ACTIVE }

    /**
     * The south western tiles of the venom clouds that lie on the shrine.
     */
    val cloudTiles: List<Position>
        get() = clouds.map { it.tile }

    private val snakelings = ArrayList<Snakeling>()
    private val clouds = ArrayList<Cloud>()
    private val orbs = ArrayList<Orb>()
    private val heldHits = ArrayList<HeldHit>()

    private var wait = 0
    private var act = 0
    private var shots = 0
    private var rangedInARow = 0
    private var mixesStyles = false
    private var nest = 0
    private var barrages = emptyList<List<Position>>()
    private var barrage = 0

    /**
     * Lets her rise, and runs the fight until it is over.
     */
    fun start() {
        foe.world.npcs.add(boss)
        appear()
        foe.world.schedule(1) { task -> if (!process()) task.cancel() }
    }

    /**
     * Shows her for the first time. She always starts in the middle, and fills the shrine with clouds.
     */
    fun appear() {
        begin(phase)
        stage = Stage.APPEARING
        wait = APPEAR_TICKS
        play(APPEARS)
    }

    /**
     * Runs one tick, and returns whether the fight goes on.
     */
    fun process(): Boolean {
        if (isOver) return false
        if (!boss.isAlive) {
            snakelings.forEach { it.perish() }
            snakelings.clear()
            abandon()
            foe.world.scheduleOnce(LOOT_TICKS) { onKill(this) }
            return false
        }
        if (!foe.isAlive || boss.state == EntityState.INACTIVE) {
            abandon()
            return false
        }
        hurtInClouds()
        snakelings.removeIf { !it.grow() }
        if (!isSubmerged) landOrbs()
        if (--wait > 0) return true
        when (stage) {
            Stage.APPEARING -> {
                stage = Stage.ACTING
                actOrDive()
            }
            Stage.ACTING -> actOrDive()
            Stage.DIVING -> comeUp()
        }
        return true
    }

    /**
     * Ends the fight and takes away the clouds and snakelings. What is in flight at the player still hits.
     */
    fun abandon() {
        if (isOver) return
        isOver = true
        orbs.clear()
        heldHits.clear()
        clouds.forEach { foe.world.removeObject(it.shown) }
        clouds.clear()
        livingSnakelings.forEach { foe.world.removeNpc(it) }
        snakelings.clear()
    }

    /**
     * Takes [hit] on her, and returns what is left of it, or null if she is under water. What was on its way when she dived
     * hits her after she came up again, and nothing hits her once the player is gone.
     */
    fun defend(hit: CombatDamage?, source: CombatAttack<*>): CombatDamage? {
        if (hit == null || isOver) return null
        if (isSubmerged) {
            heldHits += HeldHit(hit, source)
            return null
        }
        val amount = hit.rawAmount
        return if (amount > MOST_HIT) hit.cappedAt(cap(amount, random)) else hit
    }

    private fun actOrDive() {
        if (act >= phase.acts.size) {
            dive()
            return
        }
        val next = phase.acts[act++]
        val last = act == phase.acts.size
        wait = when {
            next == ZulrahAct.TAIL -> TAIL_TICKS
            last && next != ZulrahAct.SHOOT -> LAST_ORB_TICKS
            else -> ATTACK_TICKS
        }
        when (next) {
            ZulrahAct.SHOOT -> shoot()
            ZulrahAct.TAIL -> whipTail()
            ZulrahAct.CLOUDS -> spitClouds()
            ZulrahAct.SNAKELING -> spitSnakeling()
        }
    }

    private fun shoot() {
        val style = nextStyle()
        boss.interact(foe)
        if (foe.world.collisionManager.reached(boss, foe, SIGHT)) {
            play(SHOOTS)
            ZulrahAttack(this, style).apply()
        }
    }

    /**
     * The style of her next attack on the player.
     */
    fun nextStyle(): CombatDamageType {
        val first = phase.alternatesFrom
        val shot = shots++
        val style = when {
            first != null -> if (shot % 2 == 0) first else other(first)
            mixesStyles -> if (random.nextBoolean()) CombatDamageType.RANGED else CombatDamageType.MAGIC
            phase.form == ZulrahForm.SERPENTINE -> CombatDamageType.RANGED
            rangedInARow < MOST_RANGED && random.nextInt(RANGED_ONE_IN) == 0 -> CombatDamageType.RANGED
            else -> CombatDamageType.MAGIC
        }
        rangedInARow = if (style == CombatDamageType.RANGED) rangedInARow + 1 else 0
        return style
    }

    private fun other(style: CombatDamageType) =
        if (style == CombatDamageType.RANGED) CombatDamageType.MAGIC else CombatDamageType.RANGED

    /**
     * Stares at the tile where the player stands, and lets the tail come down on it.
     */
    private fun whipTail() {
        val target = foe.position
        boss.interact(null)
        boss.face(target)
        play(if (target.x < boss.position.x + boss.size() / 2) TAIL_LEFT else TAIL_RIGHT)
        WarnedTiles.warn(tilesAround(target), 0, foe.world.currentTick, TAIL_HITS_AFTER)
        foe.world.scheduleOnce(TAIL_HITS_AFTER) {
            if (!isOver && boss.isAlive && foe.isAlive && tailHits(target, foe.position)) hitWithTail()
        }
    }

    private fun tilesAround(target: Position): List<Position> =
        (-TAIL_REACH..TAIL_REACH).flatMap { x -> (-TAIL_REACH..TAIL_REACH).map { y -> target.translate(x, y) } }

    private fun hitWithTail() {
        foe.interact(null)
        foe.navigator.cancel()
        foe.walking.clear()
        foe.combat.target = null
        foe.status.add(BasicStatusEffect(foe, StatusEffectType.STUNNED, TAIL_STUN_TICKS.ticks, refreshable = true))
        // It has no style, so nothing that helps against one makes it weaker.
        foe.playSound(Sound.BIG_SEASNAKE_ATTACK)
        foe.combat.markAttackedBy(boss)
        foe.damage(TAIL_LEAST + random.nextInt(TAIL_MOST - TAIL_LEAST + 1), HitType.NORMAL, boss)
    }

    private fun spitClouds() {
        val tiles = barrages.getOrElse(barrage++) { emptyList() }.map(place)
        if (tiles.isEmpty()) return
        aim(centre(tiles.first()))
        play(SHOOTS)
        tiles.forEach { throwOrb(CLOUD_ORBS, centre(it)) { layCloud(it) } }
    }

    private fun centre(cloud: Position) = cloud.translate(1, 1)

    private fun layCloud(tile: Position) {
        clouds.removeIf { old ->
            (old.tile == tile).also { if (it) foe.world.removeObject(old.shown) }
        }
        clouds += Cloud(tile, foe.world.addObject(ImportedObjects.number(CLOUD), tile), CLOUD_TICKS)
    }

    private fun spitSnakeling() {
        val tile = place(ZulrahShrine.NESTS[nest++ % ZulrahShrine.NESTS.size])
        aim(tile)
        play(SHOOTS)
        throwOrb(EGG, tile) {
            val snakeling = Snakeling(this, tile, casts = random.nextBoolean())
            if (foe.world.npcs.add(snakeling)) {
                snakelings += snakeling
                snakeling.hatch()
            }
        }
    }

    private fun aim(tile: Position) {
        boss.interact(null)
        boss.face(tile)
    }

    private fun throwOrb(graphic: Int, tile: Position, land: () -> Unit) {
        foe.playSound(Sound.SNAKEHISS)
        LocalProjectile.followPath(boss.context)
            .setSourcePosition(boss.centre())
            .setTargetPosition(tile)
            .setId(ImportedNpcs.graphic(graphic))
            .setTiming(ZulrahAttack.LEAVES_AT, ORB_TICKS * 30 - 15)
            .setStartHeight(ZulrahAttack.MOUTH_HEIGHT)
            .setEndHeight(0)
            .setInitialSlope(20)
            .build()
            .display()
        orbs += Orb(ORB_TICKS, land)
    }

    /**
     * Counts down the orbs in the air, and lets those land that are due. They wait for her while she is under water.
     */
    private fun landOrbs() {
        val landed = orbs.filter { --it.ticks <= 0 }
        orbs.removeAll(landed.toSet())
        landed.forEach { it.land() }
    }

    private fun hurtInClouds() {
        val position = foe.position
        if (clouds.any { ZulrahShrine.isInCloud(it.tile, position) }) {
            foe.damage(1 + random.nextInt(CLOUD_MOST), HitType.VENOM, boss)
        }
        clouds.removeIf { cloud ->
            (--cloud.ticks <= 0).also { if (it) foe.world.removeObject(cloud.shown) }
        }
    }

    private fun dive() {
        stage = Stage.DIVING
        wait = DIVE_TICKS
        boss.interact(null)
        play(DIVES)
        if (foe.combat.target === boss) {
            foe.combat.target = null
            foe.interact(null)
        }
        if (foe.combat.autoRetaliateTarget === boss) foe.combat.autoRetaliateTarget = null
    }

    private fun comeUp() {
        begin(nextPhase())
        stage = Stage.APPEARING
        wait = RISE_TICKS
        boss.move(place(phase.place.tile))
        if (boss.id != phase.form.id) boss.transformKeepingLevels(phase.form.id)
        play(RISES)
        boss.interact(foe)
        // Those that were on their way when she dived.
        orbs.forEach { it.ticks = it.ticks.coerceAtMost(1) }
        heldHits.forEach { boss.submitAction(CombatDamageAction(it.damage, it.source, true)) }
        heldHits.clear()
    }

    private fun begin(next: ZulrahPhase) {
        phase = next
        act = 0
        shots = 0
        rangedInARow = 0
        barrage = 0
        mixesStyles = finishedRotations > 0 && next.form == ZulrahForm.SERPENTINE && next.alternatesFrom == null &&
                random.nextInt(ODD_PHASE_ONE_IN) == 0
        barrages = ZulrahShrine.clouds(next.acts.count { it == ZulrahAct.CLOUDS }, eastClear = eastStaysClear())
    }

    /**
     * Whether the clouds of this phase leave the eastern arm clear, which is the one away from where she comes up next.
     */
    private fun eastStaysClear(): Boolean {
        val next = rotation.phases.drop(phaseIndex + 1).firstOrNull { it.place == ZulrahPlace.EAST || it.place == ZulrahPlace.WEST }
        return next?.place != ZulrahPlace.EAST
    }

    private fun nextPhase(): ZulrahPhase {
        phaseIndex++
        if (phaseIndex >= rotation.phases.size) {
            // The last phase of a rotation is the first one of the next.
            finishedRotations++
            rotation = pickRotation()
            phaseIndex = 1
        }
        if (finishedRotations > 0 && random.nextInt(ODD_PHASE_ONE_IN) == 0) {
            val phases = ZulrahRotation.values().flatMap { it.phases }.filter { it.alternatesFrom == null }
            return phases[random.nextInt(phases.size)]
        }
        return rotation.phases[phaseIndex]
    }

    private fun pickRotation() = ZulrahRotation.values().let { it[random.nextInt(it.size)] }

    private fun play(animation: Int) =
        boss.animation(Animation(ImportedNpcs.animation(animation), AnimationPriority.HIGH))
}
