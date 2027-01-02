package game.combat.npcHooks

import api.predef.*
import api.predef.ext.contains
import game.combat.npcHooks.zulrah.Zulrah
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.block.Animation
import io.luna.game.model.mob.combat.CombatAction
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The cave krakens of the Kraken Cove, which hide under whirlpools until somebody disturbs one.
 *
 * @author cbartram
 */
object CaveKrakens {

    val KRAKEN = ImportedNpcs.npc(492)
    val WHIRLPOOL = ImportedNpcs.npc(493)

    /**
     * How far the krakens attack from.
     */
    const val RANGE = 10

    /**
     * How long a kraken without a fight stays above the water.
     */
    const val SINK_TICKS = 50

    private val ARISE = ImportedNpcs.animation(7135)

    /**
     * Where the loot of [victim] for [owner] goes: below the owner for a cave kraken and for Zulrah, whose own tile is under
     * water, and where it died for everything else. An owner more than twice the range away, who left the fight, gets nothing on the
     * shore.
     */
    fun lootPosition(victim: Npc, owner: Mob?): Position =
        if ((victim.id == KRAKEN || victim.id == WHIRLPOOL || victim is Zulrah) && owner is Player &&
            owner.position.isWithinDistance(victim.position, 2 * RANGE)) owner.position else victim.position

    /**
     * Brings the kraken of [whirlpool] up to fight [player].
     */
    fun wake(whirlpool: Npc, player: Player) {
        if (whirlpool.id != WHIRLPOOL || !whirlpool.isAlive) return
        whirlpool.transform(KRAKEN)
        whirlpool.animation(Animation(ARISE))
        whirlpool.combat.attackDelay = 3
        whirlpool.combat.attack(player)
    }

    /**
     * Turns every kraken without a fight back into its whirlpool. Called once per tick.
     */
    fun process() {
        for (npc in world.npcs.byBaseNpcIds(setOf(WHIRLPOOL))) {
            if (npc.state == EntityState.ACTIVE && npc.id == KRAKEN && npc.isAlive) sinkIfIdle(npc)
        }
    }

    private fun sinkIfIdle(npc: Npc) {
        if (npc.isLocked || npc.combat.target != null || npc.actions.contains(CombatAction::class) ||
            npc.combat.inCombat()) {
            return
        }
        val timer = npc.combat.timer
        if (!timer.isRunning || timer.durationTicks >= SINK_TICKS) {
            npc.interact(null)
            npc.combat.damageStack.clear()
            npc.resetTransform()
        }
    }
}
