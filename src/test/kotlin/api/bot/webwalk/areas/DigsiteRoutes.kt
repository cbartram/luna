package api.bot.webwalk.areas

import api.bot.zone.SubZone
import game.skill.mining.Ore
import io.luna.game.model.Position

/**
 * The ways from the Digsite side to the limestone quarry, with its eight rocks, and to the Grand Exchange.
 *
 * @author cbartram
 */
object DigsiteRoutes : AreaRoutes {

    private val EXAM_CENTRE = Position(3362, 3348)

    override val routes = mapOf(EXAM_CENTRE to listOf(SubZone.VARROCK_LIMESTONE_QUARRY, SubZone.GRAND_EXCHANGE))

    override val work = mapOf(SubZone.VARROCK_LIMESTONE_QUARRY to
            (Ore.LIMESTONE.rocks.map { it.first }.toSet() to 8))
}
