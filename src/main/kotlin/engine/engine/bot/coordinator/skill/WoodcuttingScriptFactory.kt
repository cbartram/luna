package engine.bot.coordinator.skill

import io.luna.game.model.mob.bot.memory.BotPlacesMemory.Resource
import api.bot.action.BotPyramidTravel
import api.bot.script.BotScript
import api.bot.script.ProfitGatheringGoal
import api.bot.script.VoidBotScript
import api.bot.script.recentEscape
import api.bot.action.trading.ProfitGatheringDemand
import api.bot.action.trading.GatheringLiquidity
import game.skill.Skills
import game.skill.woodcutting.cutTree.Axe
import io.luna.Luna
import game.content.hardwoodGrove.HardwoodGrove
import api.bot.zone.SubZone
import api.predef.*
import game.bot.scripts.skills.CutTreeBotScript
import game.skill.woodcutting.cutTree.Tree
import game.skill.woodcutting.cutTree.Tree.*
import io.luna.game.model.mob.bot.Bot
import kotlin.time.Duration

/**
 * Selects tree-specific methods, preserving willow training and level-based profit progression.
 * Each route carries only the trees it supports; casual bots retain a broader range of methods.
 *
 * @author lare96
 */
object WoodcuttingScriptFactory : SkillingScriptFactory(SKILL_WOODCUTTING) {
    private val GROVE = SubZone.TAI_BWO_WANNAI_HARDWOOD_GROVE

    /**
     * How often a training session considers the hardwoods outside the grove.
     */
    private const val FREE_HARDWOOD_CHANCE = 1.0 / 3.0

    /**
     * Dedicated native routes for each supported resource. Hardwood sessions retain the grove's paid admission
     * and only select it with owned trading sticks or gems accepted by Gabooty. The other hardwoods are free.
     */
    internal val routes = mapOf(
        NORMAL to setOf(SubZone.WEST_VARROCK_TREES, SubZone.EAST_EDGEVILLE_TREES, SubZone.NORTH_CATHERBY_TREES,
            SubZone.LUMBRIDGE_WOODLAND, SubZone.PISCATORIS_WOODS),
        OAK to setOf(SubZone.WEST_VARROCK_TREES, SubZone.EAST_EDGEVILLE_TREES, SubZone.NORTH_CATHERBY_TREES,
            SubZone.LUMBRIDGE_WOODLAND, SubZone.PISCATORIS_WOODS),
        ACHEY to setOf(SubZone.FELDIP_ACHEY_TREES),
        TEAK to setOf(SubZone.TAI_BWO_WANNAI_HARDWOOD_GROVE, SubZone.PRIFDDINAS_TEAKS, SubZone.NECROPOLIS_TEAKS,
            SubZone.DESERT_COAST_TEAKS),
        MAHOGANY to setOf(SubZone.TAI_BWO_WANNAI_HARDWOOD_GROVE, SubZone.PRIFDDINAS_MAHOGANIES,
            SubZone.DESERT_COAST_MAHOGANIES),
        WILLOW to setOf(SubZone.DRAYNOR_MAIN, SubZone.WEST_DRAYNOR_WILLOWS, SubZone.CATHERBY_BEACH_WILLOWS,
            SubZone.SOUTH_ARDOUGNE_WILLOWS, SubZone.NORTH_ARDOUGNE_WILLOWS,
            SubZone.EAST_ARDOUGNE_WILLOWS, SubZone.SOUTH_YANILLE_WILLOWS,
            SubZone.RIMMINGTON_COAST_WILLOWS, SubZone.PORT_SARIM_COAST_WILLOWS,
            SubZone.GNOME_STRONGHOLD_WEST_WILLOWS, SubZone.GNOME_STRONGHOLD_NORTH_WEST_WILLOW,
            SubZone.GNOME_STRONGHOLD_EAST_WILLOWS, SubZone.GNOME_STRONGHOLD_NORTH_EAST_WILLOW),
        MAPLE to setOf(SubZone.SEERS_VILLAGE_MAIN, SubZone.MCGRUBORS_NORTH_WEST_MAPLES,
            SubZone.MCGRUBORS_NORTH_MAPLES, SubZone.MCGRUBORS_NORTH_EAST_MAPLES,
            SubZone.MCGRUBORS_EAST_MAPLES, SubZone.SEERS_NORTH_WEST_FOREST_MAPLES,
            SubZone.SEERS_NORTH_CENTRAL_FOREST_MAPLES, SubZone.SEERS_NORTH_EAST_FOREST_MAPLES,
            SubZone.SEERS_NORTHERN_RIDGE_MAPLES, SubZone.SOUTH_SORCERERS_TOWER_MAPLES,
            SubZone.SEERS_SOUTH_WEST_MAPLE, SubZone.SEERS_SOUTH_EAST_MAPLES, SubZone.BARBARIAN_OUTPOST_MAPLE,
            SubZone.CORSAIR_RESOURCE_MAPLES, SubZone.GWENITH_MAPLES),
        HOLLOW to setOf(SubZone.PORT_PHASMATYS_HOLLOW_TREES, SubZone.PHASMATYS_FOREST_HOLLOW_TREES),
        YEW to setOf(SubZone.LUMBER_YARD_YEWS, SubZone.EAST_DRAYNOR_YEWS, SubZone.VARROCK_PALACE_YEWS,
            SubZone.SOUTH_FALADOR_YEWS, SubZone.SOUTH_SEERS_VILLAGE_YEWS, SubZone.WEST_CATHERBY_YEWS,
            SubZone.EDGEVILLE_YEWS, SubZone.RIMMINGTON_YEWS, SubZone.GNOME_STRONGHOLD_BANK_YEWS,
            SubZone.GNOME_STRONGHOLD_SOUTH_YEWS, SubZone.GNOME_STRONGHOLD_EAST_YEW,
            SubZone.PRIFDDINAS_YEWS, SubZone.PRIFDDINAS_GATE_YEWS, SubZone.CORSAIR_RESOURCE_YEWS,
            SubZone.PORT_PHASMATYS_YEWS, SubZone.SLEPE_ROAD_YEWS),
        MAGIC to setOf(SubZone.SORCERERS_TOWER_MAGICS, SubZone.SOUTH_SEERS_VILLAGE_MAGICS,
            SubZone.GNOME_STRONGHOLD_WEST_MAGIC, SubZone.GNOME_STRONGHOLD_BANK_MAGIC,
            SubZone.GNOME_STRONGHOLD_EAST_MAGIC, SubZone.MTA_WEST_MAGIC_TREE, SubZone.MTA_EAST_MAGIC_TREE,
            SubZone.PRIFDDINAS_MAGICS, SubZone.MYTHS_GUILD_MAGICS)
    )

    override fun getTrainingScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript =
        createScript(bot, level, zones)

    override fun getProfitScript(bot: Bot, level: Int, zones: MutableList<SubZone>): BotScript =
        profitCandidate(bot, level)?.start(zones) ?: VoidBotScript(bot)

    internal fun profitCandidate(bot: Bot, level: Int, marketOnly: Boolean = false,
                                 items: Set<Int>? = null, personal: Boolean = false): GatheringOpportunity? {
        val axes = Axe.entries.filter { it.level <= bot.woodcutting.level &&
            ProfitGatheringGoal.physical(bot, it.id) > 0L }
        if (axes.isEmpty()) return null
        val options = linkedMapOf<Tree, ProfitGatheringDemand.Quote>()
        val zonesOf = HashMap<Tree, List<SubZone>>()
        val funded = { ProfitGatheringGoal.physical(bot, HardwoodGrove.STICKS) >= HardwoodGrove.FEE }
        for (tree in routes.keys) {
            if (items != null && tree.logId !in items) continue
            if (tree.level > minOf(level, bot.woodcutting.level)) continue
            val open = openZones(bot, tree, funded)
            if (open.isEmpty()) continue
            zonesOf[tree] = open
            val chance = axes.maxOf { axe ->
                val rates = axe.chances.getValue(tree)
                Skills.successRate(rates.first, rates.second, minOf(99, bot.woodcutting.level)).coerceIn(0.0, 1.0)
            }
            if (chance <= 0.0) continue
            val ticks = Luna.settings().skills().woodcuttingSpeed().toDouble() / chance
            val preliminary = GatheringLiquidity.ordinaryOrShortage(bot, tree.logId, ticks,
                marketOnly = marketOnly, personal = personal) ?: continue
            val cost = if (GROVE in open) HardwoodGrove.FEE *
                ProfitGatheringDemand.inputPrice(bot, HardwoodGrove.STICKS) /
                preliminary.quantity.coerceIn(1, 28) else 0.0
            if (cost == 0.0) options[tree] = preliminary
            else GatheringLiquidity.ordinaryOrShortage(bot, tree.logId, ticks, cost,
                marketOnly = marketOnly, personal = personal)
                ?.let { options[tree] = it }
        }
        val tree = ProfitGatheringDemand.select(bot, options) ?: return null
        val locations = zonesOf.getValue(tree)
        return GatheringOpportunity(options.getValue(tree), locations, bot, getDuration(bot, skillId)) { duration, zones ->
            CutTreeBotScript(bot, setOf(tree), duration, zones)
        }
    }

    /**
     * The zones of [tree] that [bot] can work in now: either the paid grove, or places that ask for nothing. A bot that has
     * the grove's fee and could go to both takes one at random.
     */
    internal fun openZones(bot: Bot, tree: Tree,
                           funded: () -> Boolean = { CutTreeBotScript.groveSuppliesOwned(bot) }): List<SubZone> {
        val (paid, free) = routes[tree].orEmpty().filter { isOpen(bot, it) && bot.recentEscape?.avoids(it) != true }
            .partition { it == GROVE }
        return when {
            paid.isEmpty() || !funded() -> free
            free.isEmpty() -> paid
            else -> if (randBoolean()) paid else free
        }
    }

    /**
     * Whether nothing keeps [bot] out of [zone], including the price of a pass for the desert.
     */
    private fun isOpen(bot: Bot, zone: SubZone) = zone.entryBlocker(bot) == null &&
        (!BotPyramidTravel.leadsThroughPass(bot, zone) || BotPyramidTravel.canSupplyPass(bot))

    /**
     * Keeps the existing training/profit tree choices attached to their supported routes. The paid grove is a choice of
     * its own, so that a session in free woods never waits for its fee.
     */
    private fun createScript(bot: Bot, level: Int, zones: MutableList<SubZone>): CutTreeBotScript {
        val trees = trainingTrees(bot, level)
        val activities = ArrayList<BotSkillingActivity<Tree>>()
        for (tree in trees) {
            val (paid, free) = routes.getValue(tree).partition { it == GROVE }
            // Two or three trees at each free hardwood spot do not carry everybody who would like them best.
            val offered = paid.isEmpty() || rand(FREE_HARDWOOD_CHANCE)
            val open = if (offered) free.filter { isOpen(bot, it) } else emptyList()
            if (open.isNotEmpty()) activities.add(BotSkillingActivity(tokens = setOf(tree), zones = open.toSet()))
            if (paid.isNotEmpty() && CutTreeBotScript.groveSuppliesOwned(bot)) {
                activities.add(BotSkillingActivity(tokens = setOf(tree), zones = paid.toSet()))
            }
        }
        val activity = getBestSkillingActivity(bot, level, { it.level }, activities, Resource.TREES)
            ?: error("No woodcutting activity is available at level $level.")
        zones.clear()
        zones.addAll(activity.zones)
        return CutTreeBotScript(bot, activity.tokens, getDuration(bot, skillId), zones)
    }

    /**
     * Keeps efficient training focused on willows and gives casual bots more variety.
     */
    private fun trainingTrees(bot: Bot, level: Int): Set<Tree> {
        if (level < WILLOW.level) {
            return if (bot.personality.isDumb) setOf(NORMAL, OAK, ACHEY) else setOf(NORMAL, OAK)
        }
        if (bot.personality.isDextrous) {
            return setOf(WILLOW)
        }
        if (!bot.personality.isDumb) {
            return setOf(WILLOW, TEAK, MAPLE, MAHOGANY)
        }
        return routes.keys
    }

}
