package api.bot.webwalk.generate

import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.plan.BotConditions
import api.bot.webwalk.walk.crossing.CharterShipCrossing
import api.predef.*
import engine.obj.LadderDestination
import game.content.charterShips.CharterPort
import game.content.charterShips.CharterShips
import io.luna.game.model.Position
import io.luna.game.model.World

/**
 * Links every [CharterPort] with all the others by its charter ships.
 *
 * @author cbartram
 */
object CharterShipRouteGenerator {

    /**
     * The time to talk to the crew and find the port in its list, in ticks, on top of the trip.
     */
    private const val TALK_TICKS = 13

    /**
     * Makes a crossing for each trip between two ports that have a crew and a dock to stand on.
     */
    fun gather(report: GenerationReport, gameWorld: World = world,
               canLand: (Position) -> Boolean = LadderDestination::canLand): List<GeneratedObstacle> {
        val crews = CharterPort.entries.mapNotNull { port ->
            val crew = gameWorld.locator.findNpcs(port.dock, CharterPort.REACH) { it.id in CharterShips.CREW }.firstOrNull()
            if (crew == null || !canLand(port.dock)) {
                report.skipped += "charter ships at $port: missing crew or dock"
                null
            } else port to crew
        }
        return crews.flatMap { (from, crew) ->
            crews.map { it.first }.filter { it != from }.map { to ->
                report.count("charter ship trips")
                GeneratedObstacle(EdgeType.CROSSING, null, crew.position, from.dock, to.dock,
                                  handler = CharterShipCrossing.ID, cost = CharterShips.SAIL_TICKS + TALK_TICKS,
                                  bidirectional = false, npcId = crew.id, requirements = requirements(from, to))
            }
        }
    }

    private fun requirements(from: CharterPort, to: CharterPort) =
        Requirements(coins = from.fareTo(to),
                     flags = setOfNotNull(BotConditions.shipSearchFlag(from.search),
                                          if (to.quest == null) null else CharterShipCrossing.flag(to)))
}
