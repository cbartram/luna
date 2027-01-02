package api.bot.webwalk.walk.crossing

import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.walk.LegContext

/**
 * Moves the boulder of the Wilderness God Wars Dungeon, which is an NPC, to get to its other side.
 *
 * @author cbartram
 */
object BoulderCrossing : CrossingHandler {

    const val ID = "god_wars_boulder"

    /**
     * How far from either side the boulder can be, in tiles.
     */
    const val RADIUS = 3

    private const val MOVE = 1

    override suspend fun cross(context: LegContext, leg: PlanLeg): String? {
        val boulder = leg.action?.npcId ?: return "the crossing has no boulder"
        if (context.arrived(leg, 0)) return null
        context.walk(leg.from, 0)?.let { return it }
        context.findNpc(leg.from, setOf(boulder), RADIUS) ?: return "boulder $boulder is not at ${leg.from}"
        if (!context.closeLeftoverWindows()) return "a window stayed open"
        context.clickStrolling(MOVE, leg.from, boulder, RADIUS) { context.arrived(leg, 0) }
        return if (context.awaitArrival(leg, 0)) null else "the boulder did not let the bot through to ${leg.to}"
    }
}
