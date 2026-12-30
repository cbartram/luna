package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import game.content.wildernessGodWars.WildernessGodWars
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Wilderness God Wars Dungeon. Its jutting wall and boulder are crossed by its own script.
 *
 * @author cbartram
 */
object WildernessGodWarsDungeon : Dungeon("Wilderness God Wars Dungeon") {

    override val areas = listOf(WildernessGodWars.AREA)

    override val waysIn = listOf(WayIn(Position(3016, 3738), Position(3065, 10159, 3)))

    override val waysOut = listOf(Position(3065, 10160, 3))

    override val passages = listOf(
        Passage(Position(3066, 10148, 3), WildernessGodWars.WALL_SOUTH, WildernessGodWars.WALL_NORTH),
        Passage(Position(3066, 10148, 3), WildernessGodWars.WALL_NORTH, WildernessGodWars.WALL_SOUTH),
        Passage(Position(3053, 10165, 3), WildernessGodWars.BOULDER_WEST, WildernessGodWars.BOULDER_EAST),
        Passage(Position(3053, 10165, 3), WildernessGodWars.BOULDER_EAST, WildernessGodWars.BOULDER_WEST))

    override val allowed = listOf(
        Allowed(Check.PASSAGE, "The boulder is an NPC, so no object stands on its tile", Position(3053, 10165, 3)),
        Allowed(Check.NPC, "The boulder fills the gap that it closes", Position(3053, 10165, 3)),
        // The areas of the check ignore the floor, so the cavern above the armies has to be named here.
        Allowed(Check.MULTI, WildernessGodWars.AREA, "The empty cavern on floor 3 is single combat"))

    override val multiCombat = listOf(Area.of(3008, 10112, 3071, 10175, 0))

    override val wilderness = listOf(WildernessGodWars.AREA)
}
