package api.bot.pause

import api.bot.Suspendable
import api.bot.action.BotInteractionActionHandler
import api.bot.boss.BossOutings
import api.bot.isRealBot
import api.bot.script.BotScript
import api.bot.script.InventoryBotScript
import api.bot.script.ZonedBotScript
import api.predef.*
import game.content.randomEvents.RandomEvents
import game.skill.mining.Ore
import game.skill.woodcutting.cutTree.TreeStump
import io.luna.Luna
import io.luna.game.action.ActionType
import io.luna.game.model.Entity
import io.luna.game.model.EntityState
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.BotPauseSettings
import io.luna.game.model.mob.bot.brain.BotAttention
import io.luna.game.model.mob.controller.PlayerController
import io.luna.game.model.mob.interact.InteractionPolicy
import io.luna.game.model.`object`.GameObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.WeakHashMap
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

/**
 * The short breaks and the rare misclicks of bots, which make them look like people at a keyboard. How often they come
 * depends on the dexterity of a bot.
 *
 * A break is taken between two actions of a work script, and a misclick happens before a click on a tree or a rock. Both
 * only happen while [mayPause] holds, and a break ends as soon as it no longer does. A reflex that interrupts the script
 * ends the break with it.
 *
 * @author cbartram
 */
object BotPauses {

    private const val TICKS_PER_MINUTE = 100

    /**
     * How far a bot can be from what it misclicks beside, in tiles.
     */
    private const val MISCLICK_RANGE = 12

    /**
     * How far from the clicked object a neighbour of the same kind can be, in tiles.
     */
    private const val NEIGHBOUR_RANGE = 3

    /**
     * The tick at which each bot is due for its next break.
     */
    private val nextBreaks = WeakHashMap<Bot, Long>()

    private fun settings(): BotPauseSettings = Luna.settings().bots().pauses()

    /**
     * How often a bot pauses compared to a bot of average dexterity, from 0.5 for a very dextrous one to 1.5 for a
     * clumsy one.
     */
    internal fun rate(dexterity: Double): Double = 1.5 - dexterity.coerceIn(0.0, 1.0)

    /**
     * How many ticks a bot works until its next break.
     */
    internal fun ticksUntilBreak(everyMinutes: Int, dexterity: Double, random: Random): Long {
        val mean = everyMinutes * TICKS_PER_MINUTE / rate(dexterity)
        return (mean * (0.5 + random.nextDouble())).toLong()
    }

    /**
     * How long a break lasts, in seconds. It stays below the time after which the health page of the dashboard counts a
     * bot as standing still.
     */
    internal fun breakSeconds(longChance: Double, random: Random): Int =
        if (random.nextDouble() < longChance) random.nextInt(60, 181) else random.nextInt(5, 31)

    /**
     * Whether nothing around the bot needs it: it isn't in a fight, hurt, in the Wilderness, a minigame, an instance, a
     * boss group or a random event, has no window open, and no player waits for it.
     */
    internal fun mayPause(bot: Bot): Boolean =
        bot.isRealBot() && !bot.isEventBot && bot.state == EntityState.ACTIVE && bot.isAlive &&
                !bot.client.isPendingLogout && !bot.combat.inCombat() && bot.combat.target?.isAlive != true &&
                bot.health * 2 >= bot.skill(SKILL_HITPOINTS).staticLevel &&
                // Every place with rules of its own, such as the Wilderness or a minigame, has its own controller.
                bot.controllers.primary.javaClass == PlayerController::class.java && bot.dynamicMap == null &&
                !bot.isRuneRunning && !bot.overlays.hasWindow() && BossOutings.member(bot) == null &&
                RandomEvents.encounter(bot) == null && !playerWaits(bot)

    /**
     * Whether a player follows the bot, trades with it or walks up to it, or said something it still has to answer.
     */
    private fun playerWaits(bot: Bot): Boolean =
        bot.localHumans.any { it.interactingWith === bot } ||
                BotAttention.Notice.values().any { bot.attention.isWaiting(it) }

    /**
     * Whether the bot is between two actions.
     */
    private fun isIdle(bot: Bot): Boolean = !bot.isLocked && bot.walking.isEmpty &&
            bot.navigator.currentPending == null && bot.actions.size(ActionType.WEAK) == 0 &&
            bot.actions.size(ActionType.STRONG) == 0

    /**
     * Takes a break before the next pass of [script], if one is due and this is a good moment. A due break waits for the
     * next good moment. Only work scripts that allow
     * them take breaks.
     */
    suspend fun beforeAction(bot: Bot, script: BotScript, settings: BotPauseSettings = settings(),
                             random: Random = Random.Default) {
        if (script !is ZonedBotScript && script !is InventoryBotScript || !script.allowsBreaks) return
        if (!settings.enabled() || settings.breakEveryMinutes() == 0 || !bot.isRealBot()) return
        val now = world.currentTick
        val due = nextBreaks[bot]
        if (due == null) {
            // Bots that log in together don't all take their first break together.
            nextBreaks[bot] = now + (ticksUntilBreak(settings.breakEveryMinutes(), bot.personality.dexterity,
                random) * random.nextDouble()).toLong()
            return
        }
        if (now < due || !isIdle(bot) || !mayPause(bot)) return
        nextBreaks[bot] = now + ticksUntilBreak(settings.breakEveryMinutes(), bot.personality.dexterity, random)
        val length = breakSeconds(settings.longBreakChance(), random)
        bot.log("Taking a break of $length seconds.")
        val interrupted = Suspendable.waitFor(length.seconds) { !mayPause(bot) }
        bot.log(if (interrupted) "Cutting the break short." else "Back from the break.")
    }

    /**
     * Now and then clicks a neighbour of the same kind as [target], or steps beside it, and waits a moment. The caller
     * then clicks [target] as usual. Only trees and rocks are clicked wrong, so it never costs anything.
     *
     * @return `true` if the bot misclicked.
     */
    internal suspend fun misclick(bot: Bot, interactions: BotInteractionActionHandler, option: Int, target: Entity,
                                  settings: BotPauseSettings = settings(), random: Random = Random.Default): Boolean {
        if (option != 1 || target !is GameObject || !settings.enabled()) return false
        if (target.id !in TreeStump.TREE_ID_MAP && target.id !in Ore.ROCK_MAP) return false
        if (random.nextDouble() >= settings.misclickChance() * rate(bot.personality.dexterity)) return false
        if (bot.scriptStack.current() !is ZonedBotScript || !mayPause(bot) || bot.isLocked || bot.walking.isLocked ||
            bot.position.z != target.position.z ||
            !bot.position.isWithinDistance(target.position, MISCLICK_RANGE)) return false

        val neighbour = if (random.nextBoolean()) null else
            world.locator.findObjects(target.position, NEIGHBOUR_RANGE) { it.id == target.id && it !== target }
                .randomOrNull(random)
        if (neighbour != null) {
            bot.log("Misclicked, clicking the object ${neighbour.id} at ${neighbour.position} first.")
            val reached = withTimeoutOrNull(5.seconds) {
                interactions.approachLocally(neighbour, InteractionPolicy.STANDARD_SIZE)
            } == true
            if (reached && neighbour.state == EntityState.ACTIVE) bot.output.sendObjectInteraction(option, neighbour)
        } else {
            val step = stepBeside(target.position, random)
            bot.log("Misclicked, stepping to $step first.")
            withTimeoutOrNull(5.seconds) { bot.navigator.navigate(step, true).await() }
        }
        delay(random.nextLong(600, 1801))
        return true
    }

    /**
     * A tile two tiles from [position].
     */
    private fun stepBeside(position: Position, random: Random): Position {
        val along = random.nextInt(-2, 3)
        val side = if (random.nextBoolean()) 2 else -2
        return if (random.nextBoolean()) position.translate(side, along) else position.translate(along, side)
    }
}
