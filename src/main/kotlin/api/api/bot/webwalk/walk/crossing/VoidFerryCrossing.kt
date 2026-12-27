package api.bot.webwalk.walk.crossing

import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.walk.LegContext
import io.luna.game.model.mob.controller.PlayerController

/**
 * Sails between Port Sarim and the Void Knights' outpost with the squire's travel option, which needs no conversation.
 *
 * @author cbartram
 */
object VoidFerryCrossing : CrossingHandler {

    const val ID = "void_ferry"

    /**
     * How far from the shore its squire can be, in tiles.
     */
    const val SQUIRE_RADIUS = 10

    private const val TRAVEL = 2

    override suspend fun cross(context: LegContext, leg: PlanLeg): String? {
        val squire = leg.action?.npcId ?: return "the ferry has no squire"
        if (context.arrived(leg, 1)) return null
        if (context.bot.controllers.primary.javaClass != PlayerController::class.java) return "the squires don't sail this bot now"
        context.walk(leg.from, 0)?.let { return it }
        context.findNpc(leg.from, setOf(squire), SQUIRE_RADIUS) ?: return "squire $squire is not at ${leg.from}"
        if (!context.closeLeftoverWindows()) return "a window stayed open"
        val sailed = context.clickStrolling(TRAVEL, leg.from, squire, SQUIRE_RADIUS) { context.arrived(leg, 1) }
        return if (sailed) null else "squire $squire did not sail the bot to ${leg.to}"
    }
}
