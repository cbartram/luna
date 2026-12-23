package api.bot.action

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.bot.Suspendable.waitFor
import engine.controllers.WildernessLocatableController.wildernessLevel
import game.item.greegree.GreegreeController
import game.skill.magic.teleportSpells.HomeTeleport
import game.skill.magic.teleportSpells.TeleportAction
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration.Companion.seconds

/**
 * How bots use [HomeTeleport] to get out of a place. The web-walker plans trips with it, when nothing else leads out or it
 * saves a long walk. A bot in danger casts it right away.
 *
 * @author cbartram
 */
object BotHomeTeleport {

    /**
     * How long a bot leaves the spell alone after the game refused it, in milliseconds. Minigames and some quests forbid
     * teleports, and only trying it tells.
     */
    private const val REFUSAL_DELAY = 60_000L

    /**
     * When the game last refused this bot the spell, in epoch milliseconds.
     */
    private var Bot.homeTeleportRefusedAt by Attr.long()

    /**
     * Whether [bot] can cast the spell now, apart from how deep in the Wilderness it is. The bots of a staged event
     * stay in it. Must be called on the game thread.
     */
    fun available(bot: Bot): Boolean =
        !bot.isEventBot && HomeTeleport.cooldown(bot) == 0L &&
            System.currentTimeMillis() - bot.homeTeleportRefusedAt >= REFUSAL_DELAY &&
            !bot.status.isTeleBlocked() && bot.controllers.primary !is GreegreeController &&
            // These break in a teleport, and the bot got them for something.
            !bot.inventory.contains(TeleportAction.KARAMJAN_RUM) && !bot.inventory.contains(TeleportAction.PLAGUE_SAMPLE)

    /**
     * Casts the spell if [bot] can, by clicking it as a player does, and waits until the bot has landed.
     *
     * @return `true` if the bot is in Lumbridge now.
     */
    suspend fun cast(bot: Bot): Boolean {
        if (!available(bot) || bot.isLocked || bot.wildernessLevel > TeleportAction.MAX_WILDERNESS_LEVEL) {
            return false
        }
        val from = bot.position
        bot.output.clickButton(HomeTeleport.BUTTON)
        if (!waitFor(2.seconds) { HomeTeleport.cooldown(bot) > 0 }) {
            bot.homeTeleportRefusedAt = System.currentTimeMillis()
            bot.log("Home Teleport doesn't work at $from.")
            return false
        }
        bot.log("Teleporting home from $from.")
        // The spell locks the bot until it has landed, or died on the way.
        return waitFor(10.seconds) { !bot.isLocked } && HomeTeleport.arrived(bot)
    }
}
