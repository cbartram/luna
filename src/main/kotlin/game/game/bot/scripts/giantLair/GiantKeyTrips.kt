package game.bot.scripts.giantLair

import api.bot.boss.BossReadiness
import api.bot.boss.BossTarget
import api.bot.boss.WildernessBossTrip
import api.bot.isRealBot
import api.bot.script.byRememberedPlaces
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.ImmutableSetMultimap
import engine.bot.coordinator.CombatCoordinator
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.bot.scripts.NpcDropGatheringScript
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Decides which bots hunt giants for the key to a lair, and which ones go there with the keys that they have.
 *
 * @author cbartram
 */
object GiantKeyTrips {

    /**
     * How often a bot with one key goes to the lair when it looks for a fight, out of 1. Each further key adds as much.
     */
    const val LAIR_CHANCE = 0.25

    /**
     * How often a bot that could beat a giant hunts for a key when it looks for a fight, out of 1.
     */
    const val HUNT_CHANCE = 0.12

    /**
     * With so many keys a bot hunts for no more of them.
     */
    const val ENOUGH_KEYS = 3

    /**
     * The bots that hunt at one camp at a time, so that there are enough giants for all of them.
     */
    private const val MOST_HUNTERS = 3

    private val LONGEST_HUNT = 90.minutes
    private val LONGEST_TRIP = 60.minutes

    private val STYLES = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)

    val ALL: List<GiantLairTactics> = listOf(BryophytaTactics, OborTactics)

    fun tacticsFor(target: BossTarget): GiantLairTactics? = ALL.firstOrNull { it.target == target }

    /**
     * Whether [bot] picks up and keeps the item [id], because it is a key that it can fight for.
     */
    fun wantsKey(bot: Bot, id: Int): Boolean = ALL.any { it.lair.key == id } && !bot.preferences.isSkiller

    /**
     * How many keys to the lair of [giant] the bot owns.
     */
    fun keys(bot: Bot, giant: GiantLairTactics): Int = bot.itemTracker.count(giant.lair.key)

    /**
     * Whether [bot] has the levels, the outfit, the food and the potions for [giant] in the style [purpose].
     */
    fun isReady(bot: Bot, giant: GiantLairTactics, purpose: BotGearPurpose): Boolean =
        keys(bot, giant) > 0 && BossReadiness.ready(bot, giant.target, false, purpose)

    /**
     * Whether [bot] could beat [giant] with what it wears, whether or not it has food and potions now.
     */
    fun couldBeat(bot: Bot, giant: GiantLairTactics): Boolean =
        STYLES.any { BossReadiness.loadout(bot, giant.target, false, it) != null }

    /**
     * Rolls for a trip of [bot] to a lair, which gets likelier with each key it has.
     */
    fun toLair(bot: Bot, duration: Duration): GiantLairBotScript? {
        for (giant in ALL.shuffled()) {
            val keys = keys(bot, giant)
            if (keys > 0 && rand(minOf(1.0, LAIR_CHANCE * keys))) lairTrip(bot, giant, duration)?.let { return it }
        }
        return null
    }

    /**
     * Returns a trip of [bot] to [giant] in a style that it is ready for. A bot that only lacks potions gets them for the
     * next time.
     */
    fun lairTrip(bot: Bot, giant: GiantLairTactics, duration: Duration): GiantLairBotScript? {
        if (!bot.isRealBot() || staysAway(bot, giant.target.zone) || keys(bot, giant) == 0) return null
        val purpose = STYLES.shuffled().firstOrNull { isReady(bot, giant, it) }
        if (purpose != null) return GiantLairBotScript(bot, giant.target, purpose, minOf(duration, LONGEST_TRIP))
        if (couldBeat(bot, giant) && !WildernessBossTrip.hasPotions(bot)) WildernessBossTrip.wantPotions(bot)
        return null
    }

    /**
     * Rolls for a hunt of [bot] for its next key.
     */
    fun forKey(bot: Bot, duration: Duration): NpcDropGatheringScript? =
        if (rand(HUNT_CHANCE)) ALL.shuffled().firstNotNullOfOrNull { hunt(bot, it, duration) } else null

    /**
     * Returns a hunt of [bot] for one more key to the lair of [giant]. It ends with the first one, and other trips to the
     * same monsters bring more of them.
     */
    fun hunt(bot: Bot, giant: GiantLairTactics, duration: Duration): NpcDropGatheringScript? {
        val keys = keys(bot, giant)
        if (!bot.isRealBot() || keys >= ENOUGH_KEYS || staysAway(bot, giant.target.zone) || !couldBeat(bot, giant)) return null
        val readiness = CombatCoordinator.combatReadiness(bot, BotGearPurpose.MELEE)
        val open = giant.camps.filter {
            it.readiness <= readiness && it.zone.entryBlocker(bot) == null && !staysAway(bot, it.zone) &&
                hunters(bot, it.zone) < MOST_HUNTERS
        }
        val camp = bot.byRememberedPlaces(open, quality = { it.keyRate }) { it.zone }.firstOrNull() ?: return null
        return NpcDropGatheringScript(bot, giant.lair.key, keys + 1, minOf(duration, LONGEST_HUNT), mutableListOf(camp.zone),
            ImmutableSetMultimap.of(camp.zone, camp.monster), sellOnCompletion = false)
    }

    private fun staysAway(bot: Bot, zone: SubZone): Boolean =
        bot.recentEscape?.avoids(zone) == true || bot.findsDangerous(zone)

    /**
     * How many others hunt for a key at [zone].
     */
    private fun hunters(bot: Bot, zone: SubZone): Int = world.players.count { other ->
        other !== bot && other is Bot && other.scriptStack.scripts.any { script ->
            script is NpcDropGatheringScript && ALL.any { it.lair.key == script.itemId } && zone in script.originalZones &&
                !script.isTerminated() && !script.isFinished()
        }
    }
}
