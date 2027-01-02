package game.bot.scripts.giantLair

import api.bot.boss.BossTarget
import api.bot.zone.SubZone
import game.content.giantLairs.GiantLair
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot has to know about one giant behind a gate, beside what is the same for all of them.
 *
 * @author cbartram
 */
interface GiantLairTactics {

    /**
     * A place where bots hunt giants for the key.
     *
     * @property monster The name of the giants there.
     * @property readiness The combat readiness of the weakest bots that go there.
     * @property keyRate How often a giant there gives the key, which draws bots to a place.
     */
    data class KeyCamp(val zone: SubZone, val monster: String, val readiness: Int, val keyRate: Double)

    val target: BossTarget

    val lair: GiantLair

    /**
     * The numbers of the gate outside, of the way out inside, which takes bots out with its third option, and of the
     * chest.
     */
    val gates: Set<Int>
    val exits: Set<Int>
    val chests: Set<Int>

    val camps: List<KeyCamp>

    /**
     * Items of which a bot takes one along, if it owns one.
     */
    val tools: Set<Int> get() = emptySet()

    /**
     * Gets a bot from where it arrives to where it can fight.
     *
     * @return Whether it can fight now. It leaves the lair if not.
     */
    suspend fun arrive(script: GiantLairBotScript): Boolean = true

    /**
     * Gets a bot from where it fights to where it can reach the way out.
     *
     * @return Whether it can go to the way out now. It is asked again if not.
     */
    suspend fun depart(script: GiantLairBotScript): Boolean = true

    /**
     * Does what is more urgent at this moment than an attack on the [giant].
     *
     * @return Whether there was something to do. The bot attacks the giant if not.
     */
    suspend fun react(script: GiantLairBotScript, giant: Npc): Boolean = false

    /**
     * Plans what a bot does with the loot that it has just banked.
     */
    fun useLoot(bot: Bot) {}
}
