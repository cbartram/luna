package game.obj.entrances

import api.predef.*
import api.predef.ext.*
import io.luna.game.model.Position
import io.luna.game.model.def.GameObjectDefinition
import io.luna.game.model.mob.Player
import io.luna.game.model.`object`.GameObject

/**
 * The row boat between the shore of Gwenith and the maple trees below the cliffs to the north, which are cut off by the
 * sea. Old School RuneScape has no boat here, because players sail there themselves.
 *
 * The boat is not on the map, so the server places it. The map importer in `data/tools/maps` gives it a number that
 * changes with its list of areas, so it is found by name and option.
 *
 * @author cbartram
 */
object GwenithBoat {

    /**
     * The south western tile of the boat, which fills the three tiles of water between both shores.
     */
    val POSITION = Position(2208, 3421)

    /**
     * Where players stand on the shore of the village.
     */
    val VILLAGE = Position(2209, 3420)

    /**
     * Where players stand beside the maple trees.
     */
    val MAPLES = Position(2209, 3424)

    /**
     * Returns the numbers of the boat, which a cache without Gwenith does not have.
     */
    fun ids(): List<Int> = GameObjectDefinition.ALL.filterNotNull()
        .filter { it.name == "Row boat" && it.hasAction(0, "Travel") }.map { it.id() }

    /**
     * Puts the boat in the water.
     */
    fun place() {
        ids().firstOrNull()?.let { world.addObject(it, POSITION) }
    }

    /**
     * Finds the boat, or `null` if there is none.
     */
    fun find(): GameObject? {
        val ids = ids()
        return world.objects.findAll(POSITION).filter { it.id in ids }.findFirst().orElse(null)
    }

    /**
     * Rows [plr] to the other shore.
     */
    fun row(plr: Player) {
        val leaving = plr.position.y < POSITION.y
        Entrances.travel(plr, if (leaving) MAPLES else VILLAGE, "You board the boat...", delay = 2,
                         arrival = if (leaving) "...and row to the maple trees." else "...and row back to Gwenith.")
    }
}
