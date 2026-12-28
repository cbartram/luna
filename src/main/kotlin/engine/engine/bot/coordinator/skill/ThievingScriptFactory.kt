package engine.bot.coordinator.skill

import api.bot.action.trading.HerbloreStock
import api.predef.ext.totalItemAmount
import game.skill.farming.herb.HerbSeed
import io.luna.game.model.mob.bot.memory.BotPlacesMemory.Resource
import api.bot.action.PkRiskBudget
import api.bot.script.BotScript
import api.bot.zone.SubZone
import api.predef.*
import game.bot.scripts.skills.PickpocketBotScript
import game.bot.scripts.skills.StealBotScript
import game.bot.scripts.skills.RoguesDenBotScript
import game.skill.thieving.pickpocketNpc.ThievingNpcType
import game.skill.thieving.pickpocketNpc.ThievingNpcType.*
import game.skill.thieving.stealFromStall.ThievingStallType
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivityWeights
import kotlin.time.Duration.Companion.minutes

/**
 * Describes pickpocket and stall methods with matching locations. Personality retains the
 * training method odds and early target progression; unavailable methods fall back to basic pickpocketing.
 * Watchmen at 65, Gnomes at 75, Heroes at 80, the vyres of Darkmeyer at 82 and the elves of Prifddinas at 85 extend
 * both training and profit pickpocket selection through the same level/personality policy. Existing pickpocket scripts own food, stun handling, loot and banking;
 * profit outings pickpocket or steal gems and offer saleable loot at the market on completion.
 * Confident bots with a PK profile can pickpocket the two outdoor Wilderness rogues, subject to their normal death-loss
 * budget. Others have no such budget and would be turned away.
 * A share of all trips from level 38 goes to the Master Farmers of Draynor Village, except those of bots that need coins.
 * Native crafting, magic and scimitar stalls join the same level/personality selection as other stalls.
 * The stalls of Prifddinas are left out, because three guards of level 108 walk between them. Even thieves who steal out of
 * sight are caught there now and then, and often die.
 * Eligible training bots also attempt Rogues' Den with its independent Agility and Thieving point budgets.
 *
 * @author lare96
 */
object ThievingScriptFactory : SkillingScriptFactory(SKILL_THIEVING) {
    /**
     * The herb seeds in a bank from which a thief no longer steals more.
     */
    private const val MOST_HERB_SEEDS = 60

    override fun getTrainingScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript =
        createTrainingScript(bot, level, zones)

    override fun getProfitScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript {
        seedTrip(bot, level, zones, training = false)?.let { return it }
        val needsCoins = BotActivityWeights.needsStarterCoins(bot)
        if (needsCoins || level < ThievingStallType.GEM.level || rand(bot.personality.intelligence)) {
            return createPickpocketScript(bot, level, zones, training = false, coinsOnly = needsCoins)
        }
        zones.clear()
        zones += SubZone.ARDOUGNE_SQUARE_THIEVING
        return StealBotScript(bot, setOf(ThievingStallType.GEM), getDuration(bot, skillId), zones,
            sellOnCompletion = true)
    }

    /**
     * Retains the existing training rolls between pickpocketing, stalls, and Rogues' Den.
     */
    private fun createTrainingScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript {
        seedTrip(bot, level, zones, training = true)?.let { return it }
        if (RoguesDenBotScript.eligible(bot) && rand(0.15)) {
            zones.clear()
            zones += SubZone.ROGUES_DEN_MAZE
            return RoguesDenBotScript(bot, getDuration(bot, skillId).coerceAtLeast(20.minutes))
        }
        val shouldPickpocket = bot.personality.isDextrous || rand(bot.personality.dexterity) ||
            rand(bot.personality.intelligence) || level < ThievingStallType.VEGETABLE.level
        if (shouldPickpocket) {
            return createPickpocketScript(bot, level, zones, training = true)
        }
        val stalls = ArrayList<BotSkillingActivity<ThievingStallType>>()
        stalls.add(stall(setOf(ThievingStallType.WINE, ThievingStallType.SEED), SubZone.DRAYNOR_MAIN))
        val ardougneStalls = setOf(
            ThievingStallType.BAKERY, ThievingStallType.SILK, ThievingStallType.FUR,
            ThievingStallType.SILVER, ThievingStallType.SPICE, ThievingStallType.GEM
        )
        stalls.add(stall(ardougneStalls, SubZone.ARDOUGNE_SQUARE_THIEVING))
        stalls.add(stall(setOf(ThievingStallType.TEA), SubZone.VARROCK_TEA_STALL))
        stalls.add(stall(setOf(ThievingStallType.VEGETABLE),
            SubZone.MISCELLANIA_MARKET_STALLS, SubZone.ETCETERIA_MARKET_STALLS))
        stalls.add(stall(setOf(ThievingStallType.FISH), SubZone.RELLEKKA_MARKET_STALLS,
            SubZone.MISCELLANIA_MARKET_STALLS, SubZone.ETCETERIA_MARKET_STALLS))
        stalls.add(stall(setOf(ThievingStallType.FUR),
            SubZone.ARDOUGNE_SQUARE_THIEVING, SubZone.RELLEKKA_MARKET_STALLS))
        stalls.add(stall(setOf(ThievingStallType.CRAFTING),
            SubZone.KELDAGRIM_CRAFTING_STALL, SubZone.APE_ATOLL_MARKET_STALLS))
        stalls.add(stall(setOf(ThievingStallType.MAGIC, ThievingStallType.SCIMITAR), SubZone.APE_ATOLL_MARKET_STALLS))
        val activity = getBestSkillingActivity(bot, level, { it.level }, stalls, Resource.STALLS)
        if (activity == null) {
            return createPickpocketScript(bot, level, zones, training = true)
        }
        zones.clear()
        zones.addAll((activity.zones + stalls.filter { option ->
            option.tokens.any { it in activity.tokens }
        }.flatMap { it.zones }).distinct())
        return StealBotScript(bot, activity.tokens, getDuration(bot, skillId), zones)
    }

    /**
     * Selects a pickpocket target and its matching route.
     */
    private fun createPickpocketScript(
        bot: Bot,
        level: Int,
        zones: MutableList<SubZone>,
        training: Boolean,
        coinsOnly: Boolean = false,
        duration: kotlin.time.Duration = getDuration(bot, skillId)
    ): PickpocketBotScript {
        val options = if (coinsOnly) coinPickpockets(level) else pickpockets(bot, level, training) + listOfNotNull(
            npc(setOf(ROGUE), SubZone.WILDERNESS_ROGUE_CAMP).takeIf {
                bot.personality.confidence >= 0.5 && PkRiskBudget.hasBudget(bot)
            },
            npc(setOf(WATCHMAN), SubZone.YANILLE_WATCHMEN),
            npc(setOf(GNOME), SubZone.GNOME_STRONGHOLD_THIEVING),
            npc(setOf(HERO), SubZone.ARDOUGNE_SQUARE_THIEVING),
            npc(setOf(ELF), SubZone.PRIFDDINAS_CENTRE).takeIf { SubZone.PRIFDDINAS_CENTRE.entryBlocker(bot) == null },
            npc(setOf(VYRE), SubZone.DARKMEYER_STREETS).takeIf { SubZone.DARKMEYER_STREETS.entryBlocker(bot) == null }
        )
        val activity = getBestSkillingActivity(bot, level, { it.level }, options)
            ?: error("No pickpocket activity is available at level $level.")
        zones.clear()
        zones.addAll(activity.zones)
        for (target in activity.tokens) zones.addAll(when (target) {
            MAN_AND_WOMAN -> listOf(SubZone.LUMBRIDGE_COURT_YARD, SubZone.SEERS_VILLAGE_MAIN,
                SubZone.VARROCK_EAST_BANK, SubZone.DRAYNOR_MAIN)
            GUARD -> listOf(SubZone.FALADOR_WEST_BANK, SubZone.HOME)
            FARMER -> listOf(SubZone.NORTH_ARDOUGNE_COW_FIELD)
            else -> emptyList()
        })
        val expanded = zones.distinct()
        zones.clear()
        zones.addAll(expanded)
        return PickpocketBotScript(bot, activity.tokens, duration, zones,
            sellOnCompletion = !training)
    }

    /**
     * How often a thief goes for the seeds of Master Farmers, whatever pays or trains better. Farmers have no other
     * source of herb seeds, so it is more often while the markets run short, and never with a bank full of them.
     */
    internal fun masterFarmerShare(level: Int, ownedSeeds: Int, seedsShort: Boolean): Double = when {
        level < MASTER_FARMER.level || ownedSeeds >= MOST_HERB_SEEDS -> 0.0
        seedsShort -> 0.25
        else -> 0.1
    }

    /**
     * A trip to the Master Farmers of Draynor Village, or `null` if this one goes elsewhere.
     */
    private fun seedTrip(bot: Bot, level: Int, zones: MutableList<SubZone>, training: Boolean): PickpocketBotScript? {
        if (level < MASTER_FARMER.level || BotActivityWeights.needsStarterCoins(bot)) return null
        val owned = HerbSeed.entries.sumOf { bot.totalItemAmount(it.seedId) }
        if (!rand(masterFarmerShare(level, owned, HerbloreStock.seedsShort(bot.world)))) return null
        zones.clear()
        zones += SubZone.DRAYNOR_MAIN
        return PickpocketBotScript(bot, setOf(MASTER_FARMER), getDuration(bot, skillId), zones, sellOnCompletion = !training)
    }

    /**
     * Uses level-appropriate coin-bearing NPCs when the bot needs immediately spendable gold.
     */
    internal fun goldScript(bot: Bot, duration: kotlin.time.Duration): PickpocketBotScript? {
        if (!SkillingCoordinator.hasThievingFood(bot) ||
            !api.bot.action.BotCombatActionHandler.mayGainExperience(bot, skillId)) return null
        return createPickpocketScript(bot, bot.skill(skillId).staticLevel, mutableListOf(),
            training = false, coinsOnly = true, duration = duration)
    }

    private fun coinPickpockets(level: Int): List<BotSkillingActivity<ThievingNpcType>> {
        val target = when {
            level >= HERO.level -> HERO
            level >= PALADIN.level -> PALADIN
            level >= WATCHMAN.level -> WATCHMAN
            level >= KNIGHT_OF_ARDOUGNE.level -> KNIGHT_OF_ARDOUGNE
            level >= GUARD.level -> GUARD
            level >= WARRIOR.level -> WARRIOR
            level >= FARMER.level -> FARMER
            else -> MAN_AND_WOMAN
        }
        val zone = when (target) {
            HERO, PALADIN, KNIGHT_OF_ARDOUGNE, GUARD -> SubZone.ARDOUGNE_SQUARE_THIEVING
            WATCHMAN -> SubZone.YANILLE_WATCHMEN
            WARRIOR -> SubZone.ARDOUGNE_WARRIOR_THIEVING
            FARMER -> SubZone.NORTH_LUMBRIDGE_FARMING
            else -> SubZone.LUMBRIDGE_COURT_YARD
        }
        return listOf(npc(setOf(target), zone))
    }

    /**
     * Builds the existing staged pickpocket progression without mixing NPCs across unrelated locations.
     */
    private fun pickpockets(bot: Bot, level: Int, training: Boolean): List<BotSkillingActivity<ThievingNpcType>> {
        if (!training) {
            val target = when {
                level >= PALADIN.level -> PALADIN
                level >= KNIGHT_OF_ARDOUGNE.level -> KNIGHT_OF_ARDOUGNE
                level >= MASTER_FARMER.level -> MASTER_FARMER
                else -> MAN_AND_WOMAN
            }
            val zone = when (target) {
                PALADIN, KNIGHT_OF_ARDOUGNE -> SubZone.ARDOUGNE_SQUARE_THIEVING
                MASTER_FARMER -> SubZone.DRAYNOR_MAIN
                else -> SubZone.LUMBRIDGE_COURT_YARD
            }
            return listOf(npc(setOf(target), zone))
        }
        if (level >= GUARD.level) {
            if (bot.personality.isDextrous || rand(bot.personality.dexterity)) {
                val target = when {
                    level >= PALADIN.level -> PALADIN
                    level >= KNIGHT_OF_ARDOUGNE.level -> KNIGHT_OF_ARDOUGNE
                    else -> GUARD
                }
                return listOf(npc(setOf(target), SubZone.ARDOUGNE_SQUARE_THIEVING))
            }
            if (rand(bot.personality.intelligence)) {
                return listOf(npc(setOf(GUARD, KNIGHT_OF_ARDOUGNE, PALADIN), SubZone.ARDOUGNE_SQUARE_THIEVING))
            }
            return listOf(npc(setOf(MAN_AND_WOMAN, MASTER_FARMER), SubZone.DRAYNOR_MAIN))
        }
        val casual = !bot.personality.isDextrous && bot.personality.isDumb
        val activities = ArrayList<BotSkillingActivity<ThievingNpcType>>()
        if (level < FARMER.level || casual) {
            activities.add(npc(setOf(MAN_AND_WOMAN), SubZone.LUMBRIDGE_COURT_YARD))
        }
        if (level >= FARMER.level && (level < WARRIOR.level || casual)) {
            activities.add(npc(setOf(FARMER), SubZone.NORTH_LUMBRIDGE_FARMING))
        }
        if (level >= WARRIOR.level) {
            activities.add(npc(setOf(WARRIOR), SubZone.ARDOUGNE_WARRIOR_THIEVING))
        }
        return activities
    }

    /**
     * Associates a supported group of NPCs with its pickpocket route.
     */
    private fun npc(tokens: Set<ThievingNpcType>, zone: SubZone) =
        BotSkillingActivity(tokens = tokens, zones = setOf(zone))

    /**
     * Associates a supported group of stalls with its theft route.
     */
    private fun stall(tokens: Set<ThievingStallType>, vararg zones: SubZone) =
        BotSkillingActivity(tokens = tokens, zones = zones.toSet())
}
