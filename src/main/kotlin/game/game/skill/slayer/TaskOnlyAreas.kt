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
    class Place(val guardian: String, val area: SimpleBoxArea, vararg types: SlayerTaskType,
                private val alsoOnTask: Set<Int> = emptySet()) {

        /**
         * The NPC ids held back in this place.
         */
        val npcs: Set<Int> = types.flatMapTo(HashSet()) { it.npcs } + alsoOnTask

        /**
         * The held back ids of the listed types, a task for any of which also opens those in [alsoOnTask].
         */
        private val tasked: Set<Int> = npcs - alsoOnTask

        /**
         * Whether a task whose monsters are [task] lets a player attack the NPC with [id] here.
         */
        fun opens(id: Int, task: Set<Int>): Boolean = id in task || id in alsoOnTask && task.any { it in tasked }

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
        Place("Nieve", SimpleBoxArea.of(2368, 9728, 2495, 9855), FIRE_GIANT, HELLHOUND, BLOODVELD, ABERRANT_SPECTRE, ANKOU),
        // The cave of the metal dragons in the Brimhaven Dungeon. Luna has no bronze dragon task, so those open with
        // a task for the other two.
        Place("Hieve", SimpleBoxArea.of(2624, 9408, 2687, 9471, 0), IRON_DRAGON, STEEL_DRAGON, alsoOnTask = setOf(1590)),
        // Upper level of the Taverley Dungeon, its black dragons in the west and its blue dragons in the east
        Place("Slieve", SimpleBoxArea.of(2752, 9792, 2880, 9855, 1), BLACK_DRAGON),
        Place("Eve", SimpleBoxArea.of(2881, 9792, 2979, 9855, 1), BLUE_DRAGON),
        // Smoke Devil Dungeon
        Place("Breive", SimpleBoxArea.of(2304, 9408, 2431, 9471), SMOKE_DEVIL),
        // Upper area of the skeletal wyverns in the Asgarnian Ice Dungeon, which goes round the lower cave
        Place("Pieve", SimpleBoxArea.of(3038, 9557, 3093, 9599, 0), SKELETAL_WYVERN),
        Place("Pieve", SimpleBoxArea.of(3067, 9550, 3093, 9556, 0), SKELETAL_WYVERN),
        // Kalphite Cave, with the larvae in its middle
        Place("Buggie", SimpleBoxArea.of(3264, 9472, 3343, 9551), KALPHITE, alsoOnTask = setOf(1161)),
        // Slayer Tower basement. The floors above the ground are open to all.
        Place("Raulyn", SimpleBoxArea.of(3392, 9920, 3455, 9983, 3), BLOODVELD, GARGOYLE, NECHRYAEL, ABYSSAL_DEMON),
        // The cave of the Fremennik Slayer Dungeon above the steps. The kurasks north of the steps are open to all.
        Place("Jelly", SimpleBoxArea.of(2688, 9920, 2751, 9989, 0), KURASK),
        // Wilderness Slayer Cave. The other monsters of the cave are open to all.
        Place("Peeve", SimpleBoxArea.of(3328, 10048, 3455, 10175, 0), ABYSSAL_DEMON, DUST_DEVIL, JELLY, NECHRYAEL),
        // Kraken Cove
        Place("Lieve McCracken", SimpleBoxArea.of(2240, 9984, 2303, 10047), CAVE_KRAKEN, WATERFIEND),
    )

    /**
     * Returns the place that holds [npc] back from [player], who has no task for it, otherwise `null`.
     */
    fun closedPlace(player: Player, npc: Npc): Place? {
        val place = PLACES.firstOrNull { it.holds(npc.id, npc.position) } ?: return null
        val task = player.activeSlayerTask?.task?.npcs
        return if (task != null && place.opens(npc.id, task)) null else place
    }

    /**
     * Returns the message for [player] if they may not attack [npc] without a task for it, otherwise `null`.
     */
    fun failureMessage(player: Player, npc: Npc): String? = closedPlace(player, npc)?.let {
        "${it.guardian} only lets you attack the monsters of your Slayer task here."
    }

    /**
     * Whether [player] may attack [target]. Players are never held back.
     */
    fun permits(player: Player, target: Mob): Boolean = target !is Npc || failureMessage(player, target) == null
}
