package engine.dungeon.entries

import engine.dungeon.Allowed
import engine.dungeon.Check
import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The werewolf agility course and the skullball field below Canifis.
 *
 * @author cbartram
 */
object WerewolfCourse : Dungeon("Werewolf agility course") {

    override val areas = listOf(Area.of(3520, 9856, 3583, 9919))

    override val waysIn = listOf(WayIn(Position(3543, 3462), Position(3549, 9865)))

    override val waysOut = listOf(Position(3549, 9864))

    /** The obstacles of the course: the stepping stones, hurdles, pipes, skull slope and zip line. */
    override val passages = listOf(Passage(Position(3538, 9875), Position(3540, 9882), Position(3538, 9873)),
                                   Passage(Position(3539, 9893), Position(3539, 9894), Position(3539, 9892)),
                                   Passage(Position(3539, 9896), Position(3539, 9897), Position(3539, 9895)),
                                   Passage(Position(3539, 9899), Position(3539, 9900), Position(3539, 9898)),
                                   Passage(Position(3538, 9905), Position(3538, 9910), Position(3538, 9904)),
                                   Passage(Position(3532, 9910), Position(3530, 9910), Position(3533, 9910)),
                                   Passage(Position(3528, 9911), Position(3528, 9871), Position(3528, 9910)))

    override val allowed = listOf(
        Allowed(Check.NAMED_TILE, listOf(Area.of(3538, 9875, 3538, 9875), Area.of(3538, 9877, 3538, 9877),
                                         Area.of(3540, 9877, 3540, 9877), Area.of(3540, 9879, 3540, 9879)),
                "the stepping stones in the water, which a player only jumps over"),
        Allowed(Check.NAMED_TILE, listOf(Area.of(3528, 9895, 3528, 9895), Area.of(3528, 9890, 3528, 9890),
                                         Area.of(3528, 9886, 3528, 9886)),
                "the air over the spike pit, where a slide on the zip line can fail"))
}
