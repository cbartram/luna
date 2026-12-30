package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import game.content.revenantCaves.RevenantCaves as Caves

/**
 * The Revenant Caves below the Wilderness, which are single combat.
 *
 * @author cbartram
 */
object RevenantCaves : Dungeon("Revenant Caves") {

    override val areas = listOf(Caves.AREA)

    override val waysIn = Caves.ENTRANCES.map { WayIn(it.obj, it.to) }

    override val waysOut = Caves.EXITS.map { it.obj }

    override val wilderness = areas

    override val allowed = listOf(
        Allowed(Check.PASSAGE, "The stairs out have a script of their own, see RevenantCaves",
            *Caves.EXITS.map { it.obj }.toTypedArray()),
        Allowed(Check.NAMED_TILE, "The pillars stand over the chasms and are jumped from two tiles away",
            Position(3220, 10086), Position(3202, 10196), Position(3180, 10209), Position(3200, 10136),
            Position(3241, 10145))
    )
}
