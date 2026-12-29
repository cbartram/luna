package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Fremennik Slayer Dungeon.
 *
 * @author cbartram
 */
object FremennikSlayerDungeon : Dungeon("Fremennik Slayer Dungeon") {

    override val areas = listOf(Area.of(2688, 9920, 2815, 10047))

    override val waysIn = listOf(WayIn(Position(2797, 3614), Position(2808, 10002)))

    override val waysOut = listOf(Position(2809, 10001))

    // The steps to the cave of the kurasks for a Slayer task, stored one floor up.
    override val passages = listOf(
        Passage(Position(2703, 9990), Position(2703, 9989), Position(2703, 9991)),
        Passage(Position(2703, 9990), Position(2703, 9991), Position(2703, 9989))
    )

    override val allowed = listOf(
        Allowed(Check.PASSAGE, "A script of their own climbs the steps", Position(2703, 9990)),
        Allowed(Check.NAMED_TILE, "A corner of the zone without cannons, which is rock", Position(2815, 10047))
    )
}
