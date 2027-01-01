package api.bot.webwalk.walk.crossing

import api.bot.Suspendable.waitFor
import api.bot.action.BotLightSources
import api.bot.webwalk.generate.AreaPassageSpec
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.content.godWars.GodWarsDungeon
import game.content.mosLeHarmless.MosLeHarmlessCave
import game.skill.slayer.Slayer.activeSlayerTask
import game.skill.slayer.SlayerTaskType
import api.bot.webwalk.model.TeleportKind
import api.bot.webwalk.plan.PlanLeg
import api.bot.webwalk.plan.TeleportAvailability
import api.bot.webwalk.walk.LegContext
import api.bot.webwalk.walk.WebWalker
import api.predef.*
import api.predef.ext.*
import game.npc.spawn.shantayPass.ShantayPass
import game.npc.spawn.unkah.UnkahGuards
import game.obj.crossings.CrossingRule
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
     * The flag of a bot that may enter the cave of Mos Le'Harmless, see [canEnterMosCave].
     */
    const val MOS_CAVE_READY = "mos_le_harmless_cave_ready"

    /**
     * The flag of a bot that may climb into the God Wars Dungeon, see [canEnterGodWars].
     */
    const val GOD_WARS_READY = "god_wars_ready"

    /**
     * The longest way through is a tunnel, which takes about ten seconds.
     */
    private val TIMEOUT = 20.seconds

    /**
     * The option of a bot's click that reaches "Buy-pass", because the third one is an attack.
     */
    private const val BUY_PASS = 4

    /**
     * How far from the gate, in tiles, its guard is looked for. The guards stroll two tiles about.
     */
    private const val GUARD_DISTANCE = 8

    /**
     * Whether [bot] carries a teleport, which is the only way out of Zulrah's shrine. The Agility level that leads to
     * the boat is looked at first, because it is cheap and most bots lack it. Teleports in the bank do not count, so a
     * script that goes there has to take one along. Home Teleport doesn't either, because it may be used up on the way.
     */
    internal fun canLeaveShrine(bot: Bot): Boolean = bot.agility.level >= IsafdarForest.REQUIRED_LEVEL &&
        TeleportAvailability.usable(bot, WebWalker.teleports().filter { it.kind != TeleportKind.HOME }).isNotEmpty()

    /**
     * Whether [bot] goes into the cave of Mos Le'Harmless: only for its Slayer task, with a light source and a
     * witchwood icon that it owns.
     */
    internal fun canEnterMosCave(bot: Bot): Boolean = bot.activeSlayerTask?.task == SlayerTaskType.CAVE_HORROR &&
        BotLightSources.owned(bot, sealed = true) != null &&
        bot.itemTracker.contains(MosLeHarmlessCave.WITCHWOOD_ICON)

    /**
     * Whether [bot] can get down the hole of the God Wars Dungeon, with a rope there already or one to tie.
     */
    internal fun canEnterGodWars(bot: Bot): Boolean = GodWarsDungeon.canClimbIn(bot)

    override suspend fun cross(context: LegContext, leg: PlanLeg): String? {
        val action = leg.action ?: return "the area passage has no object"
        val id = action.objectId ?: return "the area passage has no object id"
        val position = action.objectPosition ?: return "the area passage has no object position"
        val passage = AreaPassageSpec.ALL.firstOrNull { it.from == leg.from && it.to == leg.to && id in it.objectIds }
            ?: return "unsupported area passage $id from ${leg.from} to ${leg.to}"
        val bot = context.bot
        if (context.arrived(leg, 0)) return null
        context.walk(leg.from, 0)?.let { return it }
        if (passage.requirements.coins == CrossingRule.PASS_PRICE && !bot.inventory.contains(ShantayPass.PASS)) {
            buyPass(context, leg)?.let { return it }
            context.walk(leg.from, 0)?.let { return it }
        }
        if (!context.closeLeftoverWindows() || !ShortcutMoves.ready(bot)) return "the bot is not free to cross"
        val target = context.find(position, id) ?: return "there is no object $id at $position"
        if (!world.collisionManager.reached(bot, target, passage.policy)) return "object $id is out of reach of ${leg.from}"
        if (!bot.output.sendObjectInteraction(passage.option, target)) return "could not click object $id"
        // A way can let out at one of several places. The walk goes on from there.
        val arrived = if (passage.landings.size == 1) context.awaitArrival(leg, 0, TIMEOUT) else
            waitFor(TIMEOUT) { bot.position in passage.landings && !bot.isLocked }
        return if (arrived) null else "object $id did not lead to ${leg.to}"
    }

    /**
     * Buys a Shantay pass from the guard at the gate that [leg] starts at.
     *
     * @return `null` if the bot has a pass now, or why it doesn't.
     */
    private suspend fun buyPass(context: LegContext, leg: PlanLeg): String? {
        val guard = context.findNpc(leg.from, setOf(UnkahGuards.ID), GUARD_DISTANCE) ?: return "no guard sells passes near ${leg.from}"
        if (!context.closeLeftoverWindows()) return "another window is open before buying a Shantay pass"
        val hasPass = { context.bot.inventory.contains(ShantayPass.PASS) }
        // A guard who strolls off after the sale makes the click look like a failure.
        val clicked = context.handler.interactions.interactOnLeg(BUY_PASS, guard)
        val bought = hasPass() || clicked && waitFor(LegContext.ACTION_TIMEOUT) { hasPass() }
        return if (bought) null else "the guard did not sell a Shantay pass"
    }
}
