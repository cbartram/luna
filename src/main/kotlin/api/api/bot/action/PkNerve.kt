package api.bot.action

import api.attr.Attr
import io.luna.game.model.mob.bot.Bot

/**
 * How much of its wealth a player killer dares to lose, compared with a careful one. Skill and confidence make it braver,
 * and losing fights makes it careful for a while, but never stops it.
 *
 * @author cbartram
 */
object PkNerve {

    private class Losses {
        val ticks = ArrayDeque<Long>()
    }

    private val losses = Attr.obj { Losses() }

    /**
     * Remembers that [bot] died in a fight against a player.
     */
    fun lost(bot: Bot) {
        val ticks = bot.attributes()[losses.attr].ticks
        ticks.addLast(bot.world.currentTick)
        while (ticks.size > PkSkillTuning.MOST_LOSSES) ticks.removeFirst()
    }

    /**
     * Returns what the usual share of wealth of [bot] is multiplied with.
     */
    fun of(bot: Bot): Double {
        val now = bot.world.currentTick
        val recent = bot.attributes()[losses.attr].ticks.count { now - it < PkSkillTuning.LOSS_MEMORY_TICKS }
        return PkSkillTuning.nerve(PkFightSkill.of(bot).overall(), bot.personality.confidence, recent)
    }
}
