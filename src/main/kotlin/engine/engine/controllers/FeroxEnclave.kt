package engine.controllers

import api.attr.Attr
import api.predef.*
import io.luna.game.TickTimer
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.combat.state.CombatContext

/**
 * The safe town in the Wilderness. Its tiles are not Wilderness, so nobody can be attacked on them. Barriers lead in
 * on four sides, and [mayEnter] decides who passes them.
 *
 * @author cbartram
 */
object FeroxEnclave {

    /**
     * How long after attacking a player, or being attacked by one, the barriers keep a player out.
     */
    const val FIGHT_KEEPS_OUT_TICKS = CombatContext.COMBAT_TIMER_TICKS

    /**
     * The tiles inside the walls and barriers, on every floor.
     */
    private val AREAS = listOf(
        Area.of(3123, 3622, 3124, 3639, -1),
        Area.of(3125, 3617, 3143, 3627, -1),
        Area.of(3125, 3628, 3154, 3639, -1),
        // The south east side, which the wall cuts off at a slant.
        Area.of(3144, 3620, 3147, 3627, -1),
        Area.of(3148, 3623, 3150, 3627, -1),
        Area.of(3151, 3626, 3154, 3627, -1),
        // The buildings along the north side.
        Area.of(3138, 3640, 3145, 3645, -1),
        Area.of(3147, 3640, 3156, 3645, -1),
        Area.of(3155, 3636, 3156, 3639, -1)
    )

    /**
     * The dungeon under the enclave, which is not Wilderness although its map square is.
     */
    private val DUNGEON = listOf(
        Area.of(3154, 10008, 3199, 10047),
        Area.of(3156, 9984, 3199, 10007)
    )

    /**
     * Started by the last fight of a player with another player.
     */
    private var Player.lastFight by Attr.nullableObj(TickTimer::class)

    /**
     * Whether [position] is inside the enclave.
     */
    fun contains(position: Position): Boolean = AREAS.any { it.contains(position) }

    /**
     * Whether [position] is in the dungeon under the enclave.
     */
    fun inDungeon(position: Position): Boolean = DUNGEON.any { it.contains(position) }

    /**
     * Records that [plr] attacked a player or was attacked by one.
     */
    fun fought(plr: Player) {
        plr.lastFight = TickTimer(plr.world).start()
    }

    /**
     * Whether the barriers let [plr] in. The way out is always open.
     */
    fun mayEnter(plr: Player): Boolean =
        !plr.status.isTeleBlocked() &&
            !foughtRecently(plr)

    /**
     * Whether [plr] fought another player so recently that they still count as in that fight.
     */
    fun foughtRecently(plr: Player): Boolean =
        plr.lastFight.let { it != null && it.durationTicks < FIGHT_KEEPS_OUT_TICKS }
}
