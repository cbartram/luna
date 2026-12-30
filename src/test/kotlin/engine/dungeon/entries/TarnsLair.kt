package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area
import game.obj.entrances.TarnsLair as Lair

/**
 * Tarn's Lair and the floor of the Abandoned Mine that leads to it.
 *
 * @author cbartram
 */
object TarnsLair : Dungeon("Tarn's Lair") {

    override val areas = listOf(Area.of(3136, 4544, 3199, 4671), Area.of(3392, 9600, 3455, 9663))

    override val waysIn = listOf(WayIn(Position(3440, 3232), Position(3436, 9637)),
                                 WayIn(Position(3430, 3233), Position(3405, 9631)),
                                 WayIn(Position(3429, 3225), Position(3409, 9623)))

    override val waysOut = listOf(Position(3437, 9637), Position(3404, 9631), Position(3408, 9623))

    override val passages = Lair.JUMPS.map { Passage(it.to, it.to, it.from) }

    override val shut = listOf(Shut(Position(3149, 4659), "Tarn's fight is missing."),
                               Shut(Position(3413, 9633), "The ladder leads to the lower levels of the Haunted Mine."),
                               Shut(Position(3422, 9625), "The ladder leads to the lower levels of the Haunted Mine."))
}
