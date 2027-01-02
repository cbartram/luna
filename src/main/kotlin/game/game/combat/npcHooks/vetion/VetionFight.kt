package game.combat.npcHooks.vetion

import api.predef.ext.*
import game.combat.npcHooks.CombatCompanion
import game.combat.npcHooks.WarnedTiles
import io.luna.game.model.EntityState
import io.luna.game.model.LocalGraphic
import io.luna.game.model.Position
import io.luna.game.model.chunk.ChunkUpdatableView
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.block.Animation.AnimationPriority
import io.luna.game.model.mob.block.Graphic
import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.mob.combat.damage.CombatDamageType
import io.luna.util.parser.impl.ImportedNpcs
import kotlin.random.Random

/**
 * What one life of [boss] keeps track of, who is Vet'ion or Calvar'ion. It lasts until he is back after his death, or
 * until everybody has left him.
 *
 * Nothing that he does is aimed at a player. Lightning strikes tiles that glow first, and his shield comes down on tiles
 * with a shadow. At half of his hitpoints he calls hounds, and nothing hurts him while they live. He has to be killed
 * twice: after the first time he rises again, faster and stronger, and does the same once more.
 *
 * @author cbartram
 */
class VetionFight(val boss: Npc, val stats: VetionStats, private val random: Random = Random) {

    /**
     * How far he is with the hounds of his form.
     */
    enum class Hounds { WAITING, CALLED, GUARDING, DEAD }

    /**
     * A hound that he called. It does not come back once it is dead.
     */
    class Hound(boss: Npc, id: Int, position: Position) : Npc(boss.context, id, position), CombatCompanion {

        override val leader: Mob = boss

        init {
            respawnTicks = -1
        }
    }

    companion object {

        /**
         * One of so many attacks on somebody next to him is a shield bash, and one of so many of those goes all round.
         */
        const val BASH_ROLLS = 6
        const val ALL_ROUND_ROLLS = 3

        /**
         * Ticks until lightning strikes and the shield comes down.
         */
        const val WARNING_TICKS = 3

        /**
         * Ticks that a shield bash keeps a player from attacking.
         */
        const val STAGGER_TICKS = 8

        /**
         * Ticks from falling below half of his hitpoints until his hounds appear.
         */
        const val CALL_TICKS = 3

        /**
         * The share of the damage that hurts him until then, in percent.
         */
        const val WEAKENED_PERCENT = 10

        /**
         * Ticks after his first death until he speaks and the ring strikes, and until he fades away.
         */
        const val RING_TICKS = 2
        const val FADE_TICKS = 3

        /**
         * Ticks before his first attack in a life, and in his second form, which are those that he takes to appear.
         */
        const val RISE_TICKS = 5
        const val APPEAR_TICKS = 2

        /**
         * Ticks after which he recovers in an empty den.
         */
        const val EMPTY_TICKS = 10

        private val CASTS = forms(9969, 9970)
        private val SWINGS = forms(9971, 9972)
        private val BASHES = forms(9973, 9974)
        private val CALLS = forms(9975, 9976)
        private val RISES = ImportedNpcs.animation(9977)
        private val FADES = ImportedNpcs.animation(9978)
        private val APPEARS = ImportedNpcs.animation(9979)

        private val CAST_LIGHT = listOf(ImportedNpcs.graphic(2344), ImportedNpcs.graphic(2345))
        private val SWING_LIGHT = ImportedNpcs.graphic(2348)
        private val BOLTS = listOf(ImportedNpcs.graphic(2346), ImportedNpcs.graphic(2347))
        private val SHADOW = ImportedNpcs.graphic(1446)
        private val DUST = ImportedNpcs.graphic(2184)

        private fun forms(first: Int, second: Int) =
            listOf(ImportedNpcs.animation(first), ImportedNpcs.animation(second))
    }

    private val life = boss.spawnCount
    private val called = ArrayList<Npc>()

    /**
     * Whether he is in his second form.
     */
    var isEnraged = boss.id == stats.second
        private set

    var hounds = Hounds.WAITING
        private set

    private var untilHounds = 0
    private var enragedFor = 0
    private var emptyFor = 0
    private var saidFarewell = false

    private val form get() = if (isEnraged) 1 else 0
    private val hits get() = if (isEnraged) stats.enraged else stats.calm
    private val isBelowHalf get() = boss.health * 2 <= boss.totalHealth

    /**
     * Returns how much of [damage] hurts him. His hounds protect him from all of it.
     */
    fun soften(damage: Int): Int = when {
        hounds == Hounds.GUARDING -> 0
        hounds != Hounds.DEAD && isBelowHalf -> damage * WEAKENED_PERCENT / 100
        else -> damage
    }

    /**
     * Returns the living players in the den.
     */
    fun players(): List<Player> = boss.world.players.filter {
        it.isAlive && it.state == EntityState.ACTIVE && it.position.z == boss.position.z && it.position in stats.area
    }

    /**
     * Returns the players in the den that he and his hounds may hurt. Where several can fight at once that is all of them,
     * and elsewhere the one who fights him, until another player takes over.
     */
    fun foes(): List<Player> = players().filter { boss.combat.checkMultiCombat(it) }

    /**
     * Returns his living hounds.
     */
    fun livingHounds(): List<Npc> = called.filter { it.isAlive && it.state == EntityState.ACTIVE }

    /**
     * Whether he has come back to another life since.
     */
    fun isOver() = boss.spawnCount != life

    /**
     * Moves the fight on by a tick.
     *
     * @return `false` once it is over.
     */
    fun process(): Boolean {
        if (boss.index == -1 || isOver()) {
            dismissHounds()
            if (boss.index != -1) rise()
            return false
        }
        if (!boss.isAlive) {
            if (isEnraged && !saidFarewell) {
                saidFarewell = true
                boss.speak(VetionLines.FAREWELL.random(random))
            }
            return true
        }
        if (boss.state != EntityState.ACTIVE) return true
        emptyFor = if (players().isEmpty()) emptyFor + 1 else 0
        if (emptyFor >= EMPTY_TICKS) {
            calmDown()
            return false
        }
        if (isEnraged && ++enragedFor >= stats.enragedTicks) {
            calmDown()
            return false
        }
        watchHounds()
        return true
    }

    private fun watchHounds() {
        when (hounds) {
            Hounds.WAITING -> if (isBelowHalf) {
                hounds = Hounds.CALLED
                untilHounds = CALL_TICKS
            }
            Hounds.CALLED -> if (--untilHounds <= 0) callHounds()
            Hounds.GUARDING -> if (livingHounds().isEmpty()) {
                hounds = Hounds.DEAD
                say(VetionLines.HOUNDS_DEAD)
            }
            Hounds.DEAD -> {}
        }
    }

    private fun callHounds() {
        play(CALLS[form])
        say(VetionLines.CALLS)
        boss.combat.attackDelay = maxOf(boss.combat.attackDelay, CALL_TICKS)
        val id = if (isEnraged) stats.greaterHounds else stats.hounds
        val foes = foes()
        val arrived = ArrayList<Npc>()
        for (place in VetionTiles.hounds(boss.position, floor(), stats.houndCount.random(random), random)) {
            val hound = Hound(boss, id, place)
            hound.combat.retreatPolicy = RetreatPolicy.NONE
            if (!boss.world.npcs.add(hound)) continue
            arrived += hound
            foes.randomOrNull(random)?.let { hound.combat.attack(it) }
        }
        guard(arrived)
    }

    /**
     * Lets [arrived] protect him until all of them are dead. None may have come.
     */
    internal fun guard(arrived: List<Npc>) {
        called += arrived
        hounds = if (arrived.isEmpty()) Hounds.DEAD else Hounds.GUARDING
    }

    private fun dismissHounds() {
        livingHounds().forEach { it.world.npcs.remove(it) }
        called.clear()
    }

    /**
     * Makes his next attack while [target] holds his attention.
     */
    fun attack(target: Mob) {
        if (VetionTiles.isNear(boss.position, target.position) && random.nextInt(BASH_ROLLS) == 0) bash(target)
        else castLightning()
    }

    private fun castLightning() {
        if (random.nextBoolean()) {
            play(CASTS[form])
            boss.graphic(Graphic(CAST_LIGHT[form]))
        } else {
            play(SWINGS[form])
            boss.graphic(Graphic(SWING_LIGHT))
        }
        say(VetionLines.ATTACKS)
        strike(VetionTiles.bolts(boss.position, foes().map { it.position }, floor(), stats.mostBolts, random), form)
    }

    /**
     * Lets lightning of the given [form] strike each of [tiles]. Every bolt also hurts on the tiles around it, but less. One
     * strike hits a player once, however many bolts reach the player.
     */
    private fun strike(tiles: List<Position>, form: Int) {
        val hits = if (form == 0) stats.calm else stats.enraged
        tiles.forEach { show(BOLTS[form], it) }
        WarnedTiles.warn(tiles, 1, boss.world.currentTick, WARNING_TICKS)
        boss.world.scheduleOnce(WARNING_TICKS) {
            if (!canStillHit()) return@scheduleOnce
            for (player in foes()) {
                val most = hits.lightning(tiles, player.position) ?: continue
                VetionAttack(this, player).hit(player, CombatDamageType.MAGIC, 1 + random.nextInt(most))
            }
        }
    }

    private fun bash(target: Mob) {
        val most = hits.bash
        val tiles = VetionTiles.bash(boss.position, target.position, random.nextInt(ALL_ROUND_ROLLS) == 0)
        play(BASHES[form])
        say(VetionLines.BASHES)
        tiles.forEach { show(SHADOW, it) }
        WarnedTiles.warn(tiles, 0, boss.world.currentTick, WARNING_TICKS)
        boss.world.scheduleOnce(WARNING_TICKS) {
            if (!canStillHit()) return@scheduleOnce
            tiles.forEach { show(DUST, it) }
            for (player in foes().filter { it.position in tiles }) {
                VetionAttack(this, player).hit(player, CombatDamageType.MELEE, 1 + random.nextInt(most))
                player.combat.attackDelay = maxOf(player.combat.attackDelay, STAGGER_TICKS)
                player.sendMessage("The shield bash staggers you, slowing your next attack!")
            }
        }
    }

    /**
     * Shows how the first form dies, with lightning in a ring around him. [enrage] follows as soon as he is dead.
     */
    fun fall() {
        boss.world.scheduleOnce(RING_TICKS) {
            if (isOver()) return@scheduleOnce
            boss.speak(VetionLines.REBIRTH)
            strike(VetionTiles.ring(boss.position), 1)
        }
        boss.world.scheduleOnce(FADE_TICKS) {
            if (isOver()) return@scheduleOnce
            play(FADES)
            boss.graphic(Graphic(CAST_LIGHT[1]))
        }
    }

    /**
     * Gives him his second form with all of its hitpoints and levels. The damage to the first one still counts for the
     * loot.
     */
    fun enrage() {
        val damage = boss.combat.damageStack.copy()
        become(stats.second)
        boss.combat.damageStack.restore(damage)
        play(APPEARS)
        boss.combat.attackDelay = APPEAR_TICKS
    }

    /**
     * Gives him his first form again, as if nobody had fought him.
     */
    private fun calmDown() {
        become(stats.first)
        boss.combat.damageStack.clear()
    }

    private fun become(id: Int) {
        dismissHounds()
        boss.transform(id)
        boss.health = boss.totalHealth
        boss.combat.target = null
        boss.combat.autoRetaliateTarget = null
        isEnraged = id == stats.second
        hounds = Hounds.WAITING
        enragedFor = 0
    }

    private fun rise() {
        play(RISES)
        boss.combat.attackDelay = RISE_TICKS
    }

    private fun floor() = VetionTiles.floor(stats.area, boss.basePosition)

    /**
     * Whether what he started still hits. His last death ends everything, but the ring strikes while he rises again.
     */
    private fun canStillHit() = boss.index != -1 && !isOver() && (boss.isAlive || !isEnraged)

    private fun say(lines: List<String>) {
        val line = lines.random(random)
        boss.speak(if (isEnraged) line.uppercase() else line)
    }

    private fun play(animation: Int) = boss.animation(Animation(animation, AnimationPriority.HIGH))

    private fun show(graphic: Int, tile: Position) =
        LocalGraphic(boss.context, graphic, 0, 0, tile, ChunkUpdatableView.globalView()).display()
}
