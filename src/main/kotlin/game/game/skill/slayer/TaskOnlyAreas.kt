package game.skill.slayer

import game.skill.slayer.SlayerTaskType.*
import game.skill.slayer.Slayer.activeSlayerTask
import io.luna.game.model.Position
import io.luna.game.model.area.SimpleBoxArea
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.Player

/**
 * The places where a Slayer guardian lets a player attack a monster only while their task counts it.
 *
 * Anyone may walk in, and the monsters attack as they do elsewhere. Only the listed kinds are held back, so
 * other NPCs in a place can be attacked by anyone.
 *
 * @author cbartram
 */
object TaskOnlyAreas {

    /**
     * One task only place: the [guardian] who watches it, its [area] and the [types] of monster held back there.
     */
    class Place(val guardian: String, val area: SimpleBoxArea, vararg types: SlayerTaskType) {

        /**
         * The NPC ids held back in this place.
         */
        val npcs: Set<Int> = types.flatMapTo(HashSet()) { it.npcs }

        /**
         * Whether this place holds back the NPC with [id] at [position].
         */
        fun holds(id: Int, position: Position): Boolean = id in npcs && area.contains(position)
    }

    /**
     * Every task only place.
     */
    val PLACES: List<Place> = listOf(
        // Stronghold Slayer Cave
        Place("Nieve", SimpleBoxArea.of(2368, 9728, 2495, 9855), FIRE_GIANT, HELLHOUND, BLOODVELD, ABERRANT_SPECTRE),
        // Upper level of the Taverley Dungeon, its black dragons in the west and its blue dragons in the east
        Place("Slieve", SimpleBoxArea.of(2752, 9792, 2880, 9855, 1), BLACK_DRAGON),
        Place("Eve", SimpleBoxArea.of(2886, 9792, 2979, 9855, 1), BLUE_DRAGON),
    )

    /**
     * Returns the message for [player] if they may not attack [npc] without a task for it, otherwise `null`.
     */
    fun failureMessage(player: Player, npc: Npc): String? {
        val place = PLACES.firstOrNull { it.holds(npc.id, npc.position) } ?: return null
        if (player.activeSlayerTask?.task?.npcs?.contains(npc.id) == true) return null
        return "${place.guardian} only lets you attack the monsters of your Slayer task here."
    }

    /**
     * Whether [player] may attack [target]. Players are never held back.
     */
    fun permits(player: Player, target: Mob): Boolean = target !is Npc || failureMessage(player, target) == null
}
