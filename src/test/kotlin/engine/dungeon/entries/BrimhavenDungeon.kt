package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import game.obj.entrances.BrimhavenDungeonAccess
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The Brimhaven Dungeon.
 *
 * @author cbartram
 */
object BrimhavenDungeon : Dungeon("Brimhaven Dungeon") {

    override val areas = listOf(Area.of(2624, 9408, 2751, 9599))

    override val waysIn = listOf(WayIn(Position(2743, 3154), Position(2713, 9564)))

    override val waysOut = listOf(Position(2714, 9564))

    // Vines, logs, pipes, stepping stones, crevices and the vine to the baby green dragons. The stepping stones towards
    // the islands are used from two tiles away, and the logs lie on a bridge, which players walk on one floor down.
    override val passages = BrimhavenDungeonAccess.passages.map {
        val at = if (it.key.startsWith("log_")) Position(it.position.x, it.position.y) else it.position
        Passage(at, it.to, it.from.takeIf { _ -> "island" in it.key })
    }

    override val allowed = listOf(
        Allowed(Check.NPC, "Hieve stands on a ledge above his cave, as on Old School", Position(2683, 9434)),
        Allowed(Check.NAMED_TILE, "The stepping stones lie in the lava", Position(2684, 9548), Position(2688, 9547),
            Position(2696, 9527), Position(2695, 9531))
    )
}
