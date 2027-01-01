package api.bot.script

import api.bot.action.tools.BotTools
import api.bot.isRealBot
import engine.bot.coordinator.skill.FishingScriptFactory
import game.skill.fishing.catchFish.Fish
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import java.util.Locale
import kotlin.time.Duration

/**
 * Lets a stable share of the accounts that like Fishing live from it. A fisher works towards the next fish that fighters
 * eat, catches what the market pays best for with the tools it owns, and sells the catch after each trip, raw or cooked.
 *
 * @author cbartram
 */
object BotFisher {

    /**
     * How many of a hundred accounts that like Fishing are fishers.
     */
    private const val SHARE = 25

    /**
     * The catches that make real food: tuna, lobsters, swordfish, monkfish and sharks.
     */
    val FISH = setOf(Fish.TUNA.id, Fish.LOBSTER.id, Fish.SWORDFISH.id, Fish.MONKFISH.id, Fish.SHARK.id)

    private val milestones = listOf(BotGoals.Step(Fish.TUNA.level, "tuna"), BotGoals.Step(Fish.LOBSTER.level, "lobsters"),
        BotGoals.Step(Fish.SWORDFISH.level, "swordfish"), BotGoals.Step(Fish.SHARK.level, "sharks"))

    /**
     * @return Whether the bot is one of the fishers. The answer only depends on its name and preferred skills.
     */
    fun isFisher(bot: Bot): Boolean = bot.isRealBot() && !bot.isTemporary && !bot.isEventBot &&
        Skill.FISHING in bot.preferences.skills && chosen(bot.username.orEmpty())

    internal fun chosen(username: String): Boolean = stableShare("fishing", username, "fisher") < SHARE

    /**
     * @return Whether the bot is a fisher that can go out for the fish that fighters eat.
     */
    fun isReady(bot: Bot): Boolean = isFisher(bot) && BotTools.fishesForFood(bot)

    /**
     * @return The next milestone, or `null` past the last one.
     */
    internal fun step(level: Int): BotGoals.Step? = milestones.firstOrNull { it.level > level }

    /**
     * @return A trip for the fish that fighters eat, or `null` if the bot has no tool for one, cannot get to a spot, or
     * nobody needs more of them right now.
     */
    internal fun trip(bot: Bot, level: Int, duration: Duration): BotScript? =
        FishingScriptFactory.profitCandidate(bot, level, items = FISH)?.start(ArrayList(), duration)
            ?.takeIf { it !is VoidBotScript }
}

/**
 * @return The place from `0` to `99` of an account among all accounts for one line of work. It only depends on the name,
 * so it stays the same after a restart.
 */
internal fun stableShare(skill: String, username: String, work: String): Int {
    val name = username.lowercase(Locale.ROOT).replace('_', ' ').trim()
    return if (name.isEmpty()) 100 else Math.floorMod("$skill:$name:$work".hashCode(), 100)
}
