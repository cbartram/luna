package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The God Wars Dungeon. Its rocks, ropes, ice bridge, pillar and the door of Bandos are crossed by its own scripts, and
 * the doors of the generals stay closed.
 *
 * @author cbartram
 */
object GodWarsDungeon : Dungeon("God Wars Dungeon") {

    override val areas = listOf(Area.of(2816, 5248, 2943, 5375))

    override val waysIn = listOf(WayIn(Position(2917, 3745), Position(2882, 5311, 2)))

    override val waysOut = listOf(Position(2881, 5311, 2))

    override val passages = listOf(
        Passage(Position(2913, 5300, 2), Position(2915, 5300, 1), Position(2912, 5300, 2)),
        Passage(Position(2914, 5300, 1), Position(2912, 5299, 2)),
        Passage(Position(2920, 5274, 1), Position(2919, 5274, 0), Position(2920, 5276, 1)),
        Passage(Position(2920, 5274, 0), Position(2919, 5276, 1)),
        Passage(Position(2885, 5333, 2), Position(2885, 5345, 2)),
        Passage(Position(2885, 5344, 2), Position(2885, 5332, 2)),
        Passage(Position(2871, 5270, 2), Position(2871, 5279, 2), Position(2871, 5269, 2)),
        Passage(Position(2871, 5270, 2), Position(2871, 5269, 2), Position(2871, 5279, 2)),
        Passage(Position(2851, 5333, 2), Position(2850, 5333, 2), Position(2851, 5333, 2)),
        Passage(Position(2851, 5333, 2), Position(2851, 5333, 2), Position(2850, 5333, 2)))

    override val shut = listOf(
        Shut(Position(2839, 5295, 2), "the chamber of Armadyl's general"),
        Shut(Position(2863, 5354, 2), "the chamber of Bandos' general"),
        Shut(Position(2908, 5265, 0), "the chamber of Saradomin's general"),
        Shut(Position(2925, 5332, 2), "the chamber of Zamorak's general"),
        Shut(Position(2883, 5279, 2), "the frozen door of the ancient prison"),
        Shut(Position(2884, 5279, 2), "the frozen door of the ancient prison"))

    override val multiCombat = listOf(Area.of(2816, 5248, 2943, 5375, -1))
}
