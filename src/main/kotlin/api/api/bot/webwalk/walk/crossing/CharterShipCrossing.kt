package api.bot.webwalk.walk.crossing

import api.bot.Suspendable.waitFor
import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.walk.LegContext
import api.predef.ext.*
import game.content.charterShips.CharterPort
import game.content.charterShips.CharterShips
import io.luna.game.model.mob.dialogue.OptionDialogue
import kotlin.time.Duration.Companion.seconds

/**
 * Charters one of Trader Stan's ships as a player does: talks to the crew on the dock, looks for the port in its list and
 * waits for the ship to arrive. The reflex of the bot continues what the crew says in between.
 *
 * @author cbartram
 */
object CharterShipCrossing : CrossingHandler {

    const val ID = "charter_ship"

    private val VOYAGE_TIMEOUT = 20.seconds

    /**
     * How often the bot tries to start the talk. The crew strolls along the dock, so a walk up to one of them can end
     * beside an empty tile.
     */
    private const val TALK_ATTEMPTS = 5

    /**
     * How long to wait for the first menu after a click on the crew.
     */
    private val TALK_TIMEOUT = 5.seconds

    /**
     * The flag of a bot that may sail to [port], for the ports that need a quest.
     */
    fun flag(port: CharterPort) = "charter_${port.name.lowercase()}"

    override suspend fun cross(context: LegContext, leg: PlanLeg): String? {
        val from = CharterPort.entries.firstOrNull { it.dock == leg.from } ?: return "no charter ship leaves from ${leg.from}"
        val to = CharterPort.entries.firstOrNull { it.dock == leg.to } ?: return "no charter ship sails to ${leg.to}"
        if (context.arrived(leg, 0)) return null
        context.walk(leg.from, 0)?.let { return it }
        if (!context.closeLeftoverWindows()) return "a window is already open at $from"
        if (!talk(context)) return "could not talk to the crew at $from"

        val overlays = context.bot.overlays
        val wanted = CharterShips.option(from, to)
        var menu: OptionDialogue? = null
        fun next() = overlays.getOverlay(OptionDialogue::class.java)?.takeIf { it !== menu }
        try {
            // The first menu leads to the list of ports, which has a page for each click on "more".
            repeat(CharterShips.pages(from).size + 1) {
                waitFor(LegContext.ACTION_TIMEOUT) { next() != null }
                val shown = next() ?: return "the crew at $from stopped talking"
                menu = shown
                val choice = listOf(wanted, CharterShips.CHARTER, CharterShips.MORE).firstOrNull { it in shown.options }
                    ?: return "the crew at $from offered ${shown.options}"
                if (!context.handler.widgets.clickDialogueOption(choice)) return "could not choose '$choice'"
                if (choice == wanted) {
                    return if (context.awaitArrival(leg, 0, VOYAGE_TIMEOUT)) null else "the ship did not arrive at $to"
                }
            }
            return "the crew at $from did not offer a trip to $to"
        } finally {
            if (menu != null && overlays.getOverlay(OptionDialogue::class.java) === menu) overlays.closeWindows()
        }
    }

    /**
     * Walks up to the nearest member of the crew and clicks it until its first menu is open.
     */
    private suspend fun talk(context: LegContext): Boolean {
        val bot = context.bot
        repeat(TALK_ATTEMPTS) {
            val crew = context.findNpc(bot.position, CharterShips.CREW, CharterPort.REACH) ?: return false
            if (context.handler.interactions.interactOnLeg(1, crew) &&
                waitFor(TALK_TIMEOUT) { OptionDialogue::class in bot.overlays }) return true
        }
        return false
    }
}
