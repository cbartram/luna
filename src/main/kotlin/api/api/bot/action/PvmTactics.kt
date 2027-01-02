package api.bot.action

import api.bot.action.eating.PvmEating
import api.bot.action.prayer.PvmPrayer
import engine.combat.prayer.CombatPrayer
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Looks after a bot while it fights monsters, the way a player keeps an eye on their hitpoints and prayer between
 * clicks: eating through [PvmEating], praying through [PvmPrayer], then firing special attacks through [PvmSpecial].
 *
 * @param bot The bot to look after.
 * @param boosts Whether the bot may spend prayer points on boost prayers now, and not only on protection.
 * @param stays Whether the bot goes on fighting with the food that it would otherwise keep back for getting away.
 * @param saves Whether the bot holds back its last prayer points.
 * @author lare96
 */
class PvmTactics(private val bot: Bot, boosts: () -> Boolean = { true },
                 stays: () -> Boolean = { false }, saves: () -> Boolean = { true }) {

    /**
     * Eats for the bot.
     */
    private val eating = PvmEating(bot, stays)

    /**
     * Prays for the bot.
     */
    private val prayer = PvmPrayer(bot, boosts, saves)

    /**
     * Fires special attacks for the bot.
     */
    private val special = PvmSpecial(bot)

    /**
     * Prayers the current target warrants, including ones temporarily out of points.
     */
    val intendedPrayers: Set<CombatPrayer> get() = prayer.intendedPrayers

    /**
     * Predicts prayers for a camp before supplies are packed.
     */
    fun expectedPrayers(target: Npc, melee: Boolean = !bot.combat.weapon.isRanged && !bot.combat.magic.isAutocasting):
        Set<CombatPrayer> = prayer.expectedPrayers(target, melee)

    /**
     * Looks after the bot once. Eating comes first, since it keeps the bot alive.
     *
     * @return `false` if the bot needs to leave and restock food.
     */
    suspend fun check(): Boolean {
        val fight = PvmFight.of(bot)
        val fed = eating.check(fight)
        prayer.check(fight)
        if (fed) {
            special.check(fight)
        }
        return fed
    }

    /**
     * Waits a natural moment while looking after the bot every tick.
     *
     * @param min The shortest wait.
     * @param max The longest wait.
     * @return `false` if the bot needs to leave and restock food.
     */
    suspend fun watch(min: Duration = 1200.milliseconds, max: Duration = 2400.milliseconds): Boolean {
        val end = System.currentTimeMillis() + Random.nextLong(min.inWholeMilliseconds, max.inWholeMilliseconds + 1)
        while (true) {
            if (!check()) {
                return false
            }
            val left = end - System.currentTimeMillis()
            if (left <= 0) {
                return true
            }
            delay(minOf(left, 600))
        }
    }

    /**
     * Called as the bot leaves the fight, to bank or to stop fighting. It may switch its prayers off to save points.
     */
    fun leaveFight() {
        prayer.leaveFight()
    }

    /**
     * Keeps the bot's attention on its hitpoints while it has nobody to fight for a moment.
     */
    fun attend() = eating.attend()

    /**
     * Stops attending to the bot's hitpoints, handing them back to [game.bot.scripts.EatFoodReflexScript] right away.
     */
    fun stopAttending() {
        eating.stopAttending()
    }

    /**
     * How much food to take from the bank. See [PvmEating.foodToCarry].
     */
    fun foodToCarry(heal: Int, fighting: Int): Int = eating.foodToCarry(heal, fighting)

    /**
     * Whether the bot is too hurt to start a fight without food. See [PvmEating.needsFood].
     */
    fun needsFood(): Boolean = eating.needsFood()
}
