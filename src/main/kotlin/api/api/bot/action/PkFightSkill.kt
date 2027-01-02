package api.bot.action

import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkSkill
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area
import java.util.concurrent.ThreadLocalRandom
import java.util.random.RandomGenerator

/**
 * A bot's hidden skill in one fight against a player: how fast it reacts, and whether it gets things right. It does worse
 * while it is low on health, held in place or attacked by several players.
 *
 * @param bot The fighting bot.
 * @param random The source of all rolls.
 * @author cbartram
 */
class PkFightSkill(private val bot: Bot, internal val random: RandomGenerator = ThreadLocalRandom.current()) {

    /**
     * Returns how good the bot is at [area], from 0 to 1.
     */
    fun level(area: Area): Double = of(bot).level(area)

    /**
     * Returns how good the bot is overall, from 0 to 1.
     */
    fun overall(): Double = of(bot).overall()

    /**
     * Counts what puts the bot under pressure now, from 0 to 3.
     */
    fun stress(): Int {
        var stress = 0
        if (bot.healthPercent < PkSkillTuning.STRESS_HEALTH) stress++
        if (bot.status.isImmobilized()) stress++
        if (attackers() > 1) stress++
        return stress
    }

    private fun attackers(): Int = bot.world.locator.findViewablePlayers(bot).count { it !== bot && it.combat.target === bot }

    /**
     * Rolls how many ticks pass between something a client shows and the bot's answer to it. That is never less than one.
     */
    fun reaction(area: Area): Int = PkSkillTuning.reaction(level(area), stress(), random)

    /**
     * Rolls whether the bot gets a decision right.
     */
    fun isRight(area: Area): Boolean = random.nextDouble() < PkSkillTuning.right(level(area), stress())

    /**
     * Rolls something that happens with [chance].
     */
    fun roll(chance: Double): Boolean = random.nextDouble() < chance

    /**
     * Returns one of [options] at random, or `null` without any.
     */
    fun <T> pick(options: List<T>): T? = if (options.isEmpty()) null else options[random.nextInt(options.size)]

    /**
     * Returns a decision in [area] that the bot holds on to for a while.
     */
    fun <K, V> sticky(area: Area): Sticky<K, V> = Sticky(area)

    /**
     * A decision, right or wrong, that stays until the fight looks different or the bot thinks again. Without it every
     * look would be a new roll, and a bot would correct each mistake a tick later.
     *
     * @param K What the bot looks at.
     * @param V What it decides.
     */
    inner class Sticky<K, V> internal constructor(private val area: Area) {
        private var seen: K? = null
        private var choice: V? = null
        private var until = -1L

        /**
         * Returns the standing decision for [looks], or makes a new one with [decide], which learns whether it is right.
         */
        fun decide(looks: K, decide: (Boolean) -> V): V {
            val now = bot.world.currentTick
            val standing = choice
            if (standing != null && looks == seen && now < until) return standing
            val next = decide(isRight(area))
            seen = looks
            choice = next
            until = now + PkSkillTuning.ticksSure(level(area), random)
            return next
        }

        /**
         * Forgets the decision, such as at a new opponent.
         */
        fun clear() {
            seen = null
            choice = null
        }
    }

    companion object {
        private val NONE: BotPkSkill by lazy { BotPkSkill.uniform(PkSkillTuning.DEFAULT_TALENT) }

        /**
         * Returns the hidden skill of [bot].
         */
        fun of(bot: Bot): BotPkSkill = bot.preferences.pkSkill ?: NONE
    }
}
