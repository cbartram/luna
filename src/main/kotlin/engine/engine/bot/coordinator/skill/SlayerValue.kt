package engine.bot.coordinator.skill

import api.bot.action.CombatLoadout
import api.bot.boss.BossTarget
import api.bot.combat.CampValue
import api.bot.script.findsDangerous
import api.bot.zone.SubZone
import api.predef.*
import engine.bot.coordinator.CampChoice
import engine.bot.coordinator.CombatCoordinator
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.combat.npc.CampRules
import game.skill.slayer.SlayerMaster
import game.skill.slayer.SlayerRewards
import game.skill.slayer.SlayerTaskType
import io.luna.game.model.mob.bot.Bot
import kotlin.math.pow

/**
 * What Slayer tasks are worth to a bot, worked out from what an hour at their places is worth ([CampValue]), and what
 * follows from that: which task goes before other combat, which master to ask and which task to drop.
 *
 * @author cbartram
 */
internal object SlayerValue {

    /** The combat level from which bots train Slayer, for the monsters that pay behind its levels. */
    private const val STRONG_COMBAT = 70

    /** What one point of Slayer experience counts for when a task is weighed, in coins. */
    private const val COINS_AN_EXPERIENCE = 5.0

    /** A task worth less than this share of what a master gives on average is worth paying to drop. */
    private const val POOR_SHARE = 0.5

    /** How often a strong bot pays to drop a poor task, decided once for each. */
    const val SKIP_CHANCE = 0.8

    /** Fewer kills than this are done faster than another task is worth paying for. */
    private const val LEAST_KILLS_TO_SKIP = 15

    private const val LEAST_WEIGHT = 0.01

    /**
     * What an hour of a task is worth at the best place where the bot survives it.
     *
     * @property coins The coins earned, less what the fighting costs.
     * @property experience The Slayer experience.
     * @property safe Whether there is a place where the bot is likely to live.
     */
    data class Value(val coins: Double, val experience: Double, val safe: Boolean) {
        val score get() = coins + experience * COINS_AN_EXPERIENCE
    }

    fun strong(bot: Bot): Boolean = bot.combatLevel >= STRONG_COMBAT

    /** Strong bots train Slayer, and so does a bot that favours the skill. */
    fun trains(bot: Bot): Boolean =
        SlayerScriptFactory.canTrain(bot) && (strong(bot) || SKILL_SLAYER in bot.preferences.skills)

    /**
     * @return The value of a task with places worth [places], or `null` if none could be worked out.
     */
    fun value(places: Collection<CampValue.Worth>): Value? {
        if (places.isEmpty()) return null
        return places.filter { it.deathsAnHour <= CombatCoordinator.MOST_DEATHS_AN_HOUR }
            .map { Value(it.coinsAnHour, it.hitpointsAnHour, true) }
            .maxByOrNull { it.score } ?: Value(0.0, 0.0, false)
    }

    /**
     * The chance that a task goes before other combat, by the cube of its coins against the best other place, as camps
     * are chosen. A task that can't be worked out, or that has to be replaced, goes first.
     *
     * @param bestCoins The coins an hour of the best ordinary place, or `null` if there is none to compare with.
     */
    fun firstChance(task: Value?, bestCoins: Double?): Double = when {
        task == null || !task.safe || bestCoins == null -> 1.0
        bestCoins <= 0.0 -> if (task.coins >= bestCoins) 1.0 else 0.0
        else -> (task.coins / bestCoins).coerceIn(0.0, 1.0).pow(3)
    }

    /**
     * @param tasks The tasks that a master can give and the bot survives, each with its weight at that master.
     * @return What a task from that master is worth on average.
     */
    fun average(tasks: List<Pair<Int, Value>>): Double {
        val total = tasks.sumOf { it.first }
        return if (total <= 0) 0.0 else tasks.sumOf { (weight, value) -> weight * value.score } / total
    }

    /**
     * @return How much each master is preferred, by the cube of what his tasks are worth against the best, so that
     * the others are still asked now and then. `null` if no master's tasks are worth anything.
     */
    fun masterWeights(scores: Map<SlayerMaster, Double>): Map<SlayerMaster, Double>? {
        val best = scores.values.maxOrNull()?.takeIf { it > 0.0 } ?: return null
        return scores.mapValues { (_, score) -> (score.coerceAtLeast(0.0) / best).pow(3) + LEAST_WEIGHT }
    }

    /**
     * Whether a task with [remaining] kills is so much worse than the [best] average of a master that it is worth
     * dropping.
     */
    fun poor(task: Value, remaining: Int, best: Double): Boolean =
        remaining >= LEAST_KILLS_TO_SKIP && task.score < best * POOR_SHARE

    /** What tasks, masters and other places are worth to one bot. */
    interface Appraisal {

        /**
         * @return What [type] is worth outside a Wilderness master's rules, or `null` if that can't be worked out.
         */
        fun task(type: SlayerTaskType): Value?

        /**
         * @return What [type] is worth when fought with [purpose], or `null` if that can't be worked out.
         */
        fun task(type: SlayerTaskType, purpose: BotGearPurpose): Value?

        /**
         * @return What a task from [master] is worth on average, among those the bot can be given and survives.
         */
        fun master(master: SlayerMaster): Double

        /**
         * @return The coins an hour of the best ordinary camp the bot could fight at, or `null` without one.
         */
        fun ordinaryCoins(): Double?
    }

    /** How a bot is judged, which tests replace with numbers of their own. */
    var appraise: (Bot) -> Appraisal = ::Judge

    /**
     * Judges tasks and masters for one bot at one moment. It looks at the bot's gear once, however many places it is
     * asked about. Places are judged as if the bot were there alone, so that a task it survives at the master is not
     * one that would kill it after the walk.
     */
    class Judge(private val bot: Bot) : Appraisal {

        private class Discipline(val purpose: BotGearPurpose, val hasDragonShield: Boolean,
                                 val worth: (SubZone, Set<String>) -> CampValue.Worth?)

        private val disciplines by lazy {
            listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC).mapNotNull { purpose ->
                val loadout = CombatLoadout.find(bot, purpose) ?: return@mapNotNull null
                val worth = CampChoice.judge(bot, purpose, loadout, alone = true) ?: return@mapNotNull null
                Discipline(purpose, CampRules.ownsDragonShield(bot, loadout), worth)
            }
        }

        private val tasks = HashMap<SlayerTaskType, Value?>()

        override fun task(type: SlayerTaskType): Value? = tasks.getOrPut(type) {
            value(disciplines.flatMap { places(type, it) })
        }

        override fun task(type: SlayerTaskType, purpose: BotGearPurpose): Value? =
            value(disciplines.filter { it.purpose == purpose }.flatMap { places(type, it) })

        private fun places(type: SlayerTaskType, discipline: Discipline): List<CampValue.Worth> =
            SlayerScriptFactory.valueCamps(bot, type, discipline.purpose, discipline.hasDragonShield, false)
                .mapNotNull { (zone, names) -> discipline.worth(zone, names) }

        override fun master(master: SlayerMaster): Double = average(master.tasks.mapNotNull { task ->
            val type = task.type
            if (bot.slayer.level < type.level || !type.hasAccess(bot) || !type.difficulty(bot) ||
                SlayerRewards.isBlocked(bot, master, type)) return@mapNotNull null
            task(type)?.takeIf { it.safe }?.let { task.weight to it }
        })

        override fun ordinaryCoins(): Double? = disciplines.flatMap { discipline ->
            val readiness = CombatCoordinator.combatReadiness(bot, discipline.purpose)
            CombatCoordinator.eligibleCamps(readiness, false, discipline.purpose, discipline.hasDragonShield)
                .filter { it.zone !in BossTarget.ZONES && it.zone.entryBlocker(bot) == null &&
                    !bot.findsDangerous(it.zone) }
                .mapNotNull { discipline.worth(it.zone, it.names) }
        }.filter { it.deathsAnHour <= CombatCoordinator.MOST_DEATHS_AN_HOUR }.maxOfOrNull { it.coinsAnHour }
    }
}
