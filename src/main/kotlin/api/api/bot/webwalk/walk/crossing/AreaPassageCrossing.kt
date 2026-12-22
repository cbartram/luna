package api.bot.webwalk.walk.crossing

import api.bot.webwalk.generate.AreaPassageSpec
import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.plan.TeleportAvailability
import api.bot.webwalk.walk.LegContext
import api.bot.webwalk.walk.WebWalker
import api.predef.*
import api.predef.ext.*
import game.skill.agility.IsafdarForest
import game.skill.agility.shortcut.ShortcutMoves
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.seconds

/**
 * Clicks the gates, barriers, rocks and boats of the imported areas, see [AreaPassageSpec].
 *
 * @author cbartram
 */
object AreaPassageCrossing : CrossingHandler {

    const val ID = "area_passage"

    /**
     * The flag of a bot that may take the boat to Zulrah's shrine, see [canLeaveShrine].
     */
    const val SHRINE_READY = "zulrah_shrine_ready"

    /**
     * The longest way through is a tunnel, which takes about ten seconds.
     */
    private val TIMEOUT = 20.seconds

    /**
     * Whether [bot] carries a teleport, which is the only way out of Zulrah's shrine. The Agility level that leads to
     * the boat is looked at first, because it is cheap and most bots lack it. Teleports in the bank do not count, so a
     * script that goes there has to take one along.
     */
    internal fun canLeaveShrine(bot: Bot): Boolean = bot.agility.level >= IsafdarForest.REQUIRED_LEVEL &&
        TeleportAvailability.usable(bot, WebWalker.teleports()).isNotEmpty()

    override suspend fun cross(context: LegContext, leg: PlanLeg): String? {
        val action = leg.action ?: return "the area passage has no object"
        val id = action.objectId ?: return "the area passage has no object id"
        val position = action.objectPosition ?: return "the area passage has no object position"
        val passage = AreaPassageSpec.ALL.firstOrNull { it.from == leg.from && it.to == leg.to && id in it.objectIds }
            ?: return "unsupported area passage $id from ${leg.from} to ${leg.to}"
        val bot = context.bot
        if (context.arrived(leg, 0)) return null
        context.walk(leg.from, 0)?.let { return it }
        if (!context.closeLeftoverWindows() || !ShortcutMoves.ready(bot)) return "the bot is not free to cross"
        val target = context.find(position, id) ?: return "there is no object $id at $position"
        if (!world.collisionManager.reached(bot, target, passage.policy)) return "object $id is out of reach of ${leg.from}"
        if (!bot.output.sendObjectInteraction(passage.option, target)) return "could not click object $id"
        return if (context.awaitArrival(leg, 0, TIMEOUT)) null else "object $id did not lead to ${leg.to}"
    }
}
