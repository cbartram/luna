package engine.dungeon

import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The entry of one dungeon for [DungeonCheck]. Each dungeon is one `object` of its own file in `engine.dungeon.entries`,
 * which the check finds by itself. Tiles of objects and landings are written as numbers of the map, never as numbers of
 * imported objects.
 *
 * @author cbartram
 */
abstract class Dungeon(val name: String) {

    /**
     * The tiles that belong to the dungeon, on every floor. Floor that is reached from a way in ends inside of them.
     * Land on the surface that only this place has, such as an island, belongs here too.
     */
    abstract val areas: List<Area>

    abstract val waysIn: List<WayIn>

    /**
     * The tiles of the objects that lead out. Each way in reaches at least one of them.
     */
    abstract val waysOut: List<Position>

    /**
     * Ways inside of the dungeon that a script of its own moves a player along. Ladders, stairs and the entrances of
     * `Entrance.kt` are followed without an entry.
     */
    open val passages: List<Passage> = emptyList()

    /**
     * Doors that say that they are not open yet, such as the door of a boss lair. The floor behind them is not reached.
     */
    open val shut: List<Shut> = emptyList()

    /** The parts that are multi combat. All other floor of the dungeon is not. */
    open val multiCombat: List<Area> = emptyList()

    /** The parts that are Wilderness. All other floor of the dungeon is not. */
    open val wilderness: List<Area> = emptyList()

    /** What the check finds here and is right. An exception that nothing needs fails the check. */
    open val allowed: List<Allowed> = emptyList()

    override fun toString() = name
}

/**
 * A way into a dungeon: the tile of the object that is used, and the tile that a player arrives on.
 */
data class WayIn(val at: Position, val landing: Position)

/**
 * A way that a script of its own offers: using the object on [at] moves a player to [to]. A player uses it from beside
 * the object, or from [from] for an object that is used from further away, such as a stepping stone.
 */
data class Passage(val at: Position, val to: Position, val from: Position? = null)

/**
 * A door on [at] that stays closed, and why.
 */
data class Shut(val at: Position, val reason: String)

/**
 * The kinds of findings, one for each thing that the check looks at.
 */
enum class Check {
    WAY_IN, WAY_OUT, PASSAGE, EDGE, BLACK_GROUND, NPC, ITEM, NAMED_TILE, HANDLER, MUSIC, MULTI, WILDERNESS
}

/**
 * Findings of [check] on [areas] that are right, and why. Name the tiles themselves, so that a new mistake beside them
 * is still found. Each area of the list has to be needed.
 */
data class Allowed(val check: Check, val areas: List<Area>, val reason: String) {
    constructor(check: Check, area: Area, reason: String) : this(check, listOf(area), reason)
    constructor(check: Check, tile: Position, reason: String) : this(check, listOf(tile.area()), reason)
    constructor(check: Check, reason: String, vararg tiles: Position) : this(check, tiles.map { it.area() }, reason)
}

private fun Position.area(): Area = Area.of(x, y, x, y)
