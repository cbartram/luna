package engine.dungeon.entries

import engine.dungeon.Dungeon
import engine.dungeon.Passage
import engine.dungeon.Shut
import engine.dungeon.WayIn
import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * The laboratories below Meiyerditch and the Morytania spider cave beside them.
 *
 * @author cbartram
 */
object MeiyerditchLaboratories : Dungeon("Meiyerditch laboratories") {

    override val areas = listOf(
        Area.of(3584, 9664, 3647, 9727), Area.of(3520, 9728, 3647, 9855), Area.of(3648, 9792, 3711, 9871))

    override val waysIn = listOf(
        WayIn(Position(3593, 3273), Position(3593, 9674)),
        WayIn(Position(3643, 3304), Position(3637, 9695)),
        WayIn(Position(3656, 3408), Position(3679, 9797)))

    override val waysOut = listOf(Position(3593, 9671), Position(3637, 9696), Position(3678, 9795))

    override val passages = listOf(
        Passage(Position(3540, 9772), Position(3543, 9772)), Passage(Position(3542, 9772), Position(3539, 9772)),
        Passage(Position(3555, 9784), Position(3555, 9788)), Passage(Position(3555, 9787), Position(3555, 9783)),
        Passage(Position(3560, 9813), Position(3560, 9809)), Passage(Position(3560, 9810), Position(3560, 9814)),
        Passage(Position(3678, 9819), Position(3684, 9820)), Passage(Position(3681, 9819), Position(3677, 9820)),
        Passage(Position(3690, 9836), Position(3696, 9838)), Passage(Position(3693, 9836), Position(3689, 9838)),
        Passage(Position(3677, 9843), Position(3678, 9849)), Passage(Position(3677, 9846), Position(3678, 9842)))

    override val shut = listOf(
        Shut(Position(3683, 9801), "the way to Araxxor, whose fight Luna lacks"),
        Shut(Position(3655, 9814), "the maze for which the aranea boots are needed, which Luna lacks"))

    override val multiCombat = listOf(
        Area.of(3584, 9664, 3647, 9727), Area.of(3520, 9728, 3647, 9855), Area.of(3648, 9792, 3711, 9847))
}
