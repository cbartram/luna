package api.bot.action

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.Suspendable.delay
import api.bot.Suspendable.waitFor
import api.predef.*
import engine.controllers.WildernessLocatableController.wildernessLevel
import game.item.greegree.GreegreeController
import game.skill.magic.teleportSpells.HomeTeleport
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * How bots use [HomeTeleport] to get out of a place. The web-walker plans trips with it, when nothing else leads out or it
 * saves a long walk. The cast takes long and ends when the bot is attacked, so a bot in danger first has to get clear of
 * whatever is after it, and of the monsters that would attack it where it sits down.
 *
 * @author cbartram
 */
object BotHomeTeleport {

    /**
     * How long a bot leaves the spell alone after a cast that failed, in milliseconds. Minigames and some quests forbid
     * teleports, which only trying it tells, and where a bot was attacked during the cast it soon is again.
     */
    private const val RETRY_DELAY = 60_000L

    /**
     * How long a bot tries to get clear of danger. A fight is only over ten seconds after the last hit.
     */
    private val CLEAR_TIMEOUT = 30.seconds

    /**
     * The most time that the cast can take.
     */
    private val CAST_TIMEOUT = 30.seconds

    /**
     * When a cast of this bot last failed, in epoch milliseconds.
     */
    private var Bot.homeTeleportFailedAt by Attr.long()

    /**
     * Whether [bot] can plan a trip with the spell now, apart from how deep in the Wilderness it is. A bot that flees from
     * the Wilderness keeps running while something is after it. Must be called on the game thread.
     */
    fun available(bot: Bot): Boolean = ready(bot) && !bot.combat.inCombat() &&
        (!bot.actionHandler.combat.isFleeingWilderness || threat(bot) == null)

    /**
     * Whether nothing but danger keeps [bot] from casting the spell. The bots of a staged event stay in it.
     */
    private fun ready(bot: Bot): Boolean =
        !bot.isEventBot && HomeTeleport.cooldown(bot) == 0L &&
            System.currentTimeMillis() - bot.homeTeleportFailedAt >= RETRY_DELAY &&
            !bot.status.isTeleBlocked() && bot.controllers.primary !is GreegreeController &&
            // These break in a teleport, and the bot got them for something.
            !bot.inventory.contains(TeleportAction.KARAMJAN_RUM) && !bot.inventory.contains(TeleportAction.PLAGUE_SAMPLE)

    /**
     * Finds a player who is after [bot], or a monster that is or would be.
     */
    private fun threat(bot: Bot): Mob? =
        world.locator.findViewablePlayers(bot) { it !== bot && it.isAlive && it.combat.target === bot }.firstOrNull()
            ?: BotRoadDanger.prowler(bot)

    /**
     * Runs from whatever threatens [bot] until nothing does and its last fight is over, for up to [CLEAR_TIMEOUT]. The bot
     * doesn't fight back meanwhile, except against a player in the Wilderness.
     *
     * @return `true` if the bot can sit down where it is now.
     */
    private suspend fun getClear(bot: Bot): Boolean {
        val combat = bot.actionHandler.combat
        val previousDisabled = bot.combat.isExplicitlyDisabled
        val previousReflex = bot.reflex.isDisableCombatReflex
        val giveUpAt = System.currentTimeMillis() + CLEAR_TIMEOUT.inWholeMilliseconds
        try {
            while (System.currentTimeMillis() < giveUpAt && bot.isAlive && !bot.isLocked) {
                val threat = threat(bot)
                if (threat == null && !bot.combat.inCombat()) {
                    return true
                }
                bot.reflex.isDisableCombatReflex = true
                bot.combat.isDisabled = true
                bot.combat.target = null
                if (threat != null && bot.walking.isEmpty && combat.runFrom(threat) == null) {
                    return false
                }
                delay(600.milliseconds)
            }
            return false
        } finally {
            bot.combat.isDisabled = previousDisabled
            bot.reflex.isDisableCombatReflex = previousReflex
        }
    }

    /**
     * Casts the spell if [bot] can, by clicking it as a player does, and stays put until the bot has landed or the cast has
     * failed. A bot in danger gets clear of it first ([getClear]). The cast ends when the script that called this is paused,
     * stopped or out of time, so that the bot isn't taken away later from whatever it does next.
     *
     * @return `true` if the bot is in Lumbridge now.
     */
    suspend fun cast(bot: Bot): Boolean {
        fun tooDeep() = bot.wildernessLevel > TeleportAction.MAX_WILDERNESS_LEVEL
        if (!ready(bot) || bot.isLocked || tooDeep()) {
            return false
        }
        // The way out of a danger can lead deeper into the Wilderness.
        if (!getClear(bot) || tooDeep()) {
            bot.homeTeleportFailedAt = System.currentTimeMillis()
            bot.log("Can't get clear of danger at ${bot.position} to cast Home Teleport.")
            return false
        }
        val from = bot.position
        bot.output.clickButton(HomeTeleport.BUTTON)
        var started = false
        // The wait for the next one starts on the tick that the cast ends, unless something came in between.
        fun succeeded() = HomeTeleport.cooldown(bot) > 0
        try {
            started = waitFor(2.seconds) { HomeTeleport.isCasting(bot) }
            if (started) {
                bot.log("Casting Home Teleport at $from.")
                waitFor(CAST_TIMEOUT) { !HomeTeleport.isCasting(bot) }
            }
        } finally {
            HomeTeleport.stopCasting(bot)
            if (!succeeded()) {
                bot.homeTeleportFailedAt = System.currentTimeMillis()
                bot.log(if (started) "Home Teleport was interrupted at $from." else "Home Teleport doesn't work at $from.")
            }
        }
        if (!succeeded()) {
            return false
        }
        // The teleport locks the bot until it has landed, or died on the way.
        return waitFor(10.seconds) { !bot.isLocked } && HomeTeleport.arrived(bot)
    }
}
