package game.bot.scripts.combat.npc

import api.bot.action.CombatLoadout
import api.bot.script.ZonedBotScript
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import com.google.common.collect.ImmutableSetMultimap
import engine.bot.coordinator.CombatCoordinator
import engine.bot.gear.BotGearPurpose
import game.bot.scripts.NpcCombatScript
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Trips of bots to the zombie pirates of the low Wilderness Chaos Temple, for the runes, armour and coins they drop.
 *
 * @author cbartram
 */
internal object ZombiePirateTrips {

    private val CAMP = SubZone.LVL_12_WILDERNESS_CHAOS_TEMPLE

    /**
     * The combat level in melee from which bots go.
     */
    const val READINESS = 35

    private val TARGETS: ImmutableSetMultimap<SubZone, String> = ImmutableSetMultimap.of(CAMP, "Zombie pirate")

    /**
     * Returns a trip for [bot], or `null` if it has no weapon or supplies for it, is too weak, or keeps away.
     */
    fun candidate(bot: Bot, duration: Duration): NpcCombatScript? {
        val outfit = CombatLoadout.find(bot, BotGearPurpose.MELEE) ?: return null
        if (outfit.gear[Equipment.WEAPON] == null ||
            CombatCoordinator.combatReadiness(bot, BotGearPurpose.MELEE) < READINESS ||
            bot.recentEscape?.avoids(CAMP) == true || CAMP.entryBlocker(bot) != null ||
            !CampRules.suppliesOwned(bot, CAMP)) {
            return null
        }
        return NpcCombatScript(bot, minOf(duration, 90.minutes), mutableListOf(CAMP), TARGETS)
    }

    /**
     * Whether [script] is such a trip, and not one of the scripts that build on the same fight for another purpose.
     */
    fun isTrip(script: ZonedBotScript): Boolean =
        script.javaClass == NpcCombatScript::class.java && CAMP in script.originalZones
}
