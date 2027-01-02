package game.combat.npcHooks.bryophyta

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import game.combat.npcHooks.CombatCompanion
import io.luna.game.action.impl.NpcRetreatAction.RetreatPolicy
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.util.parser.impl.ImportedNpcs
import java.util.Random

/**
 * The growthlings of one [boss].
 *
 * Once she has lost a quarter of her health, each attack by her or on her may call three of them. Nothing but poison
 * and venom hurts her while one of them lives. She calls no others before they are dead and she has rested.
 *
 * @author cbartram
 */
class BryophytaFight(private val boss: Npc, private val random: Random = Random()) {

    companion object {

        val BRYOPHYTA = ImportedNpcs.npc(8195)
        val GROWTHLING = ImportedNpcs.npc(8194)

        /**
         * The width and length of her feet.
         */
        const val SIZE = 3

        /**
         * One attack in so many calls growthlings, and how many of them come.
         */
        const val CALL_ROLLS = 5
        const val GROWTHLINGS = 3

        /**
         * Ticks from one call until she can call again.
         */
        const val REST_TICKS = 20

        private var Npc.fight by Attr.nullableObj(BryophytaFight::class)

        /**
         * Returns the fight of [boss], which begins with the first question about it.
         */
        fun of(boss: Npc): BryophytaFight = boss.fight ?: BryophytaFight(boss).also { boss.fight = it }

        /**
         * Returns whether somebody with [health] of [most] hitpoints has lost a quarter of them.
         */
        fun isWounded(health: Int, most: Int): Boolean = health * 4 <= most * 3

        /**
         * Returns the tiles on which growthlings can appear around a [boss], without those that are [blocked].
         */
        fun places(boss: Position, blocked: (Position) -> Boolean): List<Position> {
            val places = ArrayList<Position>()
            for (x in -1..SIZE) {
                for (y in -1..SIZE) {
                    if (x in 0 until SIZE && y in 0 until SIZE) continue
                    val place = boss.translate(x, y)
                    if (!blocked(place)) places += place
                }
            }
            return places
        }
    }

    /**
     * A growthling, which does not come back once it is dead.
     */
    class Growthling(boss: Npc, position: Position) : Npc(boss.context, GROWTHLING, position), CombatCompanion {

        override val leader: Mob = boss

        init {
            respawnTicks = -1
            combat.retreatPolicy = RetreatPolicy.NONE
        }
    }

    private val called = ArrayList<Npc>()

    /**
     * The tick from which on she can call again.
     */
    private var restedAt = 0L

    /**
     * Returns the growthlings that are alive.
     */
    fun growthlings(): List<Npc> = called.filter { it.isAlive && it.state == EntityState.ACTIVE }

    /**
     * Whether growthlings protect her.
     */
    val isProtected: Boolean get() = growthlings().isNotEmpty()

    /**
     * Counts one attack by her or on her, which may call growthlings that go for [foe].
     */
    fun countAttack(foe: Mob) {
        if (!boss.isAlive || !isWounded(boss.health, boss.totalHealth) || isProtected) return
        if (boss.world.currentTick < restedAt || random.nextInt(CALL_ROLLS) != 0) return
        call(foe)
    }

    private fun call(foe: Mob) {
        restedAt = boss.world.currentTick + REST_TICKS
        val places = places(boss.position) { boss.world.collisionManager.isBlocked(it, false) }.shuffled(random)
        for (place in places.take(GROWTHLINGS)) {
            val growthling = Growthling(boss, place)
            if (!boss.world.npcs.add(growthling)) continue
            protect(growthling)
            growthling.combat.attack(foe)
        }
    }

    /**
     * Lets [growthling] protect her until it is dead.
     */
    internal fun protect(growthling: Npc) {
        called += growthling
    }

    /**
     * Takes the growthlings away, after her death.
     */
    fun end() {
        growthlings().forEach { it.world.npcs.remove(it) }
        called.clear()
    }
}
