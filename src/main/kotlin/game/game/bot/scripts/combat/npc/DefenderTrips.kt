package game.bot.scripts.combat.npc

import api.bot.action.CombatLoadout
import api.bot.action.food.BotFood
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.predef.*
import com.google.common.collect.ImmutableSetMultimap
import engine.bot.coordinator.CombatCoordinator
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.bot.scripts.combat.DefenderBotScript
import game.content.warriorsGuild.CyclopsRoom
import game.content.warriorsGuild.Defender
import game.obj.crossings.CrossingRule
import io.luna.game.model.Position
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Decides which bots go to the cyclopes of the Warriors' Guild for their next defender, and to which room.
 *
 * @author cbartram
 */
object DefenderTrips {

    /**
     * A cyclops room as bots use it.
     *
     * @property zone The part of the room where they fight.
     * @property door Where they stand to show a defender, outside of the room.
     * @property minimum The combat readiness of the weakest bots that go there.
     */
    enum class Camp(val room: CyclopsRoom, val zone: SubZone, val door: Position, val minimum: Int) {
        TOP_FLOOR(CyclopsRoom.TOP_FLOOR, SubZone.WARRIORS_GUILD_CYCLOPES, Position(2845, 3540, 2), 65),
        BASEMENT(CyclopsRoom.BASEMENT, SubZone.WARRIORS_GUILD_BASEMENT, Position(2909, 9969), 80)
    }

    val ZONES: Set<SubZone> = Camp.entries.map { it.zone }.toSet()

    /**
     * How often a bot that trains melee goes for its next defender, out of 1.
     */
    const val TRAINING_CHANCE = 0.4

    /**
     * How often any other bot that fights goes for its next defender, out of 1.
     */
    const val PROFIT_CHANCE = 0.15

    /**
     * The name of the monsters in both rooms.
     */
    private const val CYCLOPS = "Cyclops"

    /**
     * The bots that hunt in one room at a time, so that there are enough cyclopes for all of them.
     */
    private const val MOST_HUNTERS = 8

    private val LONGEST_TRIP = 90.minutes

    fun campOf(zone: SubZone?): Camp? = Camp.entries.firstOrNull { it.zone == zone }

    /**
     * Why [bot] can't enter the guild, or `null` if it may.
     */
    fun entryBlocker(bot: Bot): String? =
        if (CrossingRule.WARRIORS_GUILD.allows(bot, true)) null
        else "the bot is too weak for the Warriors' Guild"

    /**
     * The highest defender that [bot] owns and has not shown yet, also if it is in the bank.
     */
    fun unshown(bot: Bot): Defender? = owned(bot)?.takeIf { it > (Defender.shown(bot) ?: return@takeIf true) }

    /**
     * The next defender for [bot], or `null` if it has all of them or could not wear the next one.
     */
    fun wanted(bot: Bot): Defender? {
        val best = listOfNotNull(Defender.shown(bot), owned(bot)).maxOrNull()
        val next = if (best == null) Defender.entries.first() else best.next ?: return null
        return next.takeIf { EquipmentDefinition.ALL.get(it.id).orElse(null)?.meetsAllRequirements(bot) == true }
    }

    /**
     * Whether the item [id] is the defender that [bot] is after.
     */
    fun wantsDrop(bot: Bot, id: Int): Boolean {
        val defender = Defender.of(id) ?: return false
        return defender == wanted(bot)
    }

    /**
     * Returns a trip for the next defender, or `null` if [bot] wants none, is too weak, has too little food or keeps
     * away, or if enough others hunt in the room.
     */
    fun candidate(bot: Bot, duration: Duration): DefenderBotScript? {
        val wanted = wanted(bot) ?: return null
        val camp = Camp.entries.first { it.room == CyclopsRoom.of(wanted) }
        if (entryBlocker(bot) != null || BotFood.count(bot) < BotFood.MONSTER_TRIP ||
            CombatCoordinator.combatReadiness(bot, BotGearPurpose.MELEE) < camp.minimum ||
            bot.recentEscape?.avoids(camp.zone) == true || bot.findsDangerous(camp.zone) ||
            hunters(bot, camp.zone) >= MOST_HUNTERS) return null
        if (CombatLoadout.find(bot, BotGearPurpose.MELEE)?.gear?.get(Equipment.WEAPON) == null) return null
        return DefenderBotScript(bot, minOf(duration, LONGEST_TRIP), mutableListOf(camp.zone),
                                 ImmutableSetMultimap.of(camp.zone, CYCLOPS))
    }

    /**
     * Rolls for a trip of [bot] while it trains melee, which also trains [skill], or any skill if that is -1.
     */
    fun training(bot: Bot, duration: Duration, skill: Int = -1): DefenderBotScript? =
        if (rand(TRAINING_CHANCE)) candidate(bot, duration)?.also { it.trainingGoal = skill } else null

    /**
     * Rolls for a trip of [bot] while it does not train melee.
     */
    fun forProfit(bot: Bot, duration: Duration): DefenderBotScript? =
        if (rand(PROFIT_CHANCE)) candidate(bot, duration) else null

    /**
     * The highest defender that [bot] owns.
     */
    fun owned(bot: Bot): Defender? = Defender.entries.lastOrNull { bot.itemTracker.contains(it.id) }

    /**
     * How many others are on a trip to [zone].
     */
    private fun hunters(bot: Bot, zone: SubZone): Int = world.players.count { other ->
        other !== bot && other is Bot && other.scriptStack.scripts.any {
            it is DefenderBotScript && zone in it.originalZones && !it.isTerminated() && !it.isFinished()
        }
    }
}
