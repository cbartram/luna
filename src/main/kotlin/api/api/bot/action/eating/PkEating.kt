package api.bot.action.eating

import api.bot.action.PkFightSkill
import api.bot.action.PkSkillTuning
import io.luna.game.model.mob.Player
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotPkSkill.Area

/**
 * Decides when a bot eats in a fight against a player.
 *
 * A bot that is good at it works out what can hit it next. Others go by the worst hit they took so far, and eat too
 * early, when food is wasted, or too late. All of them need time to react.
 *
 * @param bot The fighting bot.
 * @param skill Its skill in this fight.
 * @author cbartram
 */
class PkEating(private val bot: Bot, private val skill: PkFightSkill) {

    private var careful = false
    private var hits = 0.0
    private var worstHit = bot.totalHealth * PkSkillTuning.unknownHit(skill.level(Area.EATING))
    private var readyAt: Long? = null

    init {
        think()
    }

    /**
     * Returns whether the bot eats now.
     *
     * @param needed Whether somebody who pays attention would eat.
     * @param hasFood Whether there is anything to eat. Without it every bot goes by [needed], because it has to get away.
     */
    fun wants(needed: Boolean, hasFood: Boolean = true): Boolean {
        val now = bot.world.currentTick
        val hit = bot.combat.lastDamageReceived
        if (hit != null && hit.attacker is Player) worstHit = maxOf(worstHit, hit.rawAmount.toDouble())
        val alarmed = when {
            bot.health >= bot.totalHealth -> false
            !hasFood || careful && needed -> needed
            else -> bot.health <= worstHit * hits
        }
        if (!alarmed) {
            readyAt = null
            return false
        }
        // The bot's own client shows a hit at the end of this tick, so the first answer to it comes in the next one.
        val ready = readyAt ?: (now + skill.reaction(Area.EATING)).also { readyAt = it }
        return now >= ready
    }

    /**
     * Tells the bot that it is well, so that it needs time again to notice the next danger.
     */
    fun calmDown() {
        readyAt = null
    }

    /**
     * Makes up the bot's mind about the next meal, after it ate. While it still needs to eat it goes on at once, because it
     * has noticed already.
     */
    fun ate() = think()

    private fun think() {
        val level = skill.level(Area.EATING)
        careful = skill.roll(PkSkillTuning.careful(level))
        hits = if (careful) PkSkillTuning.margin(level) else PkSkillTuning.mealHits(level, skill.random)
    }
}
