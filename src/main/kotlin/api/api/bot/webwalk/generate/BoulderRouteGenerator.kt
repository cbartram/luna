package api.bot.webwalk.generate

import api.bot.webwalk.model.EdgeType
import api.bot.webwalk.model.Requirements
import api.bot.webwalk.walk.crossing.BoulderCrossing
import api.predef.world
import engine.obj.LadderDestination
import game.content.wildernessGodWars.WildernessGodWars
import io.luna.game.model.Position
import io.luna.game.model.World
import io.luna.game.model.mob.Skill
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Connects the two sides of the boulder in the Wilderness God Wars Dungeon, for bots that are strong enough to move it.
 *
 * @author cbartram
 */
object BoulderRouteGenerator {

    /**
     * Generates one crossing for each direction. A boulder that is not in the world, or a side that nobody can stand on, is
     * reported instead.
     */
    fun gather(report: GenerationReport, gameWorld: World = world,
               canLand: (Position) -> Boolean = LadderDestination::canLand): List<GeneratedObstacle> {
        val id = ImportedNpcs.npc(WildernessGodWars.BOULDER)
        val east = WildernessGodWars.BOULDER_EAST
        val west = WildernessGodWars.BOULDER_WEST
        val boulder = gameWorld.npcs.firstOrNull {
            it.id == id && it.basePosition.isWithinDistance(east, BoulderCrossing.RADIUS)
        }
        if (boulder == null || !canLand(east) || !canLand(west)) {
            report.skipped += "God Wars boulder between $east and $west: missing boulder or legal landing"
            return emptyList()
        }
        return listOf(east to west, west to east).map { (from, to) ->
            report.count("God Wars boulder")
            GeneratedObstacle(EdgeType.CROSSING, null, boulder.basePosition, from, to,
                              handler = BoulderCrossing.ID, cost = 4,
                              requirements = Requirements(skills = mapOf(Skill.STRENGTH to WildernessGodWars.STRENGTH_LEVEL)),
                              bidirectional = false, npcId = id)
        }
    }
}
