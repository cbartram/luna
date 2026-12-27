package api.bot.webwalk.generate

import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.walk.crossing.VoidFerryCrossing
import api.predef.world
import engine.obj.LadderDestination
import game.content.pestControl.PestControl
import io.luna.game.model.Position
import io.luna.game.model.World

/**
 * Connects Port Sarim with the Void Knights' outpost, whose squires sail anybody across for free. Charter ships ask a fare
 * for the same trip.
 *
 * @author cbartram
 */
object VoidFerryRouteGenerator {

    /**
     * The squire who sails to the outpost, and the one who sails back.
     */
    const val SARIM_SQUIRE = 3801
    const val OUTPOST_SQUIRE = 3800

    /**
     * Generates one crossing for each direction. A squire who is not in the world, or a shore that nobody can stand on, is
     * reported instead.
     */
    fun gather(report: GenerationReport, gameWorld: World = world,
               canLand: (Position) -> Boolean = LadderDestination::canLand): List<GeneratedObstacle> =
        listOf(Triple(SARIM_SQUIRE, PestControl.SARIM, PestControl.OUTPOST),
               Triple(OUTPOST_SQUIRE, PestControl.OUTPOST, PestControl.SARIM)).mapNotNull { (id, from, to) ->
            val squire = gameWorld.npcs.firstOrNull {
                it.id == id && it.basePosition.isWithinDistance(from, VoidFerryCrossing.SQUIRE_RADIUS)
            }
            if (squire == null || !canLand(from) || !canLand(to)) {
                report.skipped += "Void Knight ferry from $from to $to: missing squire or legal landing"
                null
            } else {
                report.count("Void Knight ferries")
                GeneratedObstacle(EdgeType.CROSSING, null, squire.basePosition, from, to,
                    handler = VoidFerryCrossing.ID, cost = 6, bidirectional = false, npcId = id)
            }
        }
}
