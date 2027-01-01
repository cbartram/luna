package game.bot.scripts.combat

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.action.BotCombatActionHandler
import api.bot.action.BotCombatActionHandler.Companion.isPkParticipant
import api.bot.action.PkClanPolicy
import api.bot.script.BotScript.ActionSafety
import api.bot.social.BotFriendships
import api.predef.*
import engine.controllers.WildernessLocatableController.levelAt
import game.bot.scripts.WitnessedPkEscapeBotScript
import game.content.wildernessLairs.WildernessLair
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import kotlin.math.abs

/**
 * What bots in the lair of a Wilderness boss do when player killers come into view, before the first hit. Each bot sizes
 * up everybody once: some leave, and some go on with the boss.
 *
 * @author cbartram
 */
object LairLookout {

    /** How often a bot looks around, in ticks. */
    private const val INTERVAL = 5

    private var Bot.nextLookout by Attr.long()
    private var Bot.sizedUp by Attr.obj { emptySet<Long>() }

    /**
     * Lets [bot] look around, and returns whether it leaves.
     */
    @JvmStatic
    fun respond(bot: Bot): Boolean {
        val tick = bot.world.currentTick
        if (tick < bot.nextLookout) return false
        bot.nextLookout = tick + INTERVAL
        if (LairParty.targetOf(bot) == null || WildernessLair.at(bot.position) !in WildernessLair.BOSS_LAIRS) return false
        val parent = bot.scriptStack.current() ?: return false
        if (parent is CombatBotScript || parent is WitnessedPkEscapeBotScript || !parent.allowsCombatResponse ||
            bot.combat.inCombat() && bot.combat.lastCombatWith is Player || !ActionSafety.COMBAT.allows(bot) ||
            bot.actionHandler.combat.isFleeingWilderness || BotCombatActionHandler.hasWitnessedEscapeOwner(bot)) return false

        val pkers = bot.world.locator.findViewablePlayers(bot).filter { isThreat(bot, it) }
        val known = bot.sizedUp
        bot.sizedUp = pkers.mapTo(HashSet()) { it.usernameHash }
        val newcomer = pkers.firstOrNull { it.usernameHash !in known } ?: return false
        if (!rand(chanceToLeave(bot.personality.confidence, LairParty.canTake(bot, pkers)))) return false
        bot.log("Leaving the lair because ${newcomer.username} came in.")
        bot.scriptStack.pushHead(WitnessedPkEscapeBotScript(bot, newcomer.position, newcomer.username, parent))
        return true
    }

    private fun isThreat(bot: Bot, other: Player): Boolean =
        other !== bot && other.isAlive && isPkParticipant(other) && !LairParty.together(bot, other) &&
            !BotFriendships.areFriends(bot, other) && !PkClanPolicy(bot).apparentAlly(other) &&
            abs(other.combatLevel - bot.combatLevel) <= levelAt(bot.position)

    /**
     * How likely a bot with [confidence] leaves before anything happens. It is less so if it [canTake] the newcomers.
     */
    internal fun chanceToLeave(confidence: Double, canTake: Boolean): Double {
        val calm = if (confidence.isFinite()) confidence.coerceIn(0.0, 1.0) else 0.5
        return ((1.0 - calm) * 0.8 + if (canTake) -0.25 else 0.3).coerceIn(0.05, 0.95)
    }
}
