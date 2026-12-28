package engine.bot.coordinator.skill

import api.bot.action.BotFarmingActionHandler
import api.bot.action.trading.NativeOutputDemand
import api.bot.script.BotHerbFarmer
import api.bot.script.BotHerbalist
import api.bot.script.findsDangerous
import api.bot.script.recentEscape
import api.bot.zone.SubZone
import api.predef.farming
import game.bot.scripts.skills.FarmingBotScript
import game.bot.scripts.skills.FarmingBotScript.Visit
import game.skill.farming.Farming
import game.skill.farming.herb.HerbPatchLocation
import game.skill.farming.herb.HerbSeed
import game.skill.farming.patch.FarmingPatch
import game.skill.herblore.identifyHerb.Herb
import io.luna.game.model.Position
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Plans one trip around every herb patch the bot can reach. Seeds, tools and compost are packed once, and patches that
 * still grow are left alone. All herbs grow on the same clock, so patches sown in one trip are ripe together.
 *
 * @author cbartram
 */
internal object HerbRuns {

    /**
     * The most time one trip takes, with shopping and banking.
     */
    val LONGEST = 30.minutes

    /**
     * The herb patches that bots farm. The one on the roof of the Troll Stronghold is left to players.
     */
    val PATCHES: List<HerbPatchLocation> = HerbPatchLocation.entries.filter { it in FarmingBotScript.SITES }

    /**
     * The herbs of the potions that brewers train on and sell, the most wanted first. Prayer potions come before all.
     */
    private val brewed: List<HerbSeed> by lazy {
        val potions = listOf(BotHerbalist.Brew.PRAYER, BotHerbalist.Brew.SUPER_RESTORE, BotHerbalist.Brew.SUPER_STRENGTH,
            BotHerbalist.Brew.SUPER_ATTACK, BotHerbalist.Brew.ENERGY, BotHerbalist.Brew.STRENGTH, BotHerbalist.Brew.ATTACK)
        potions.mapNotNull { brew -> HerbSeed.entries.firstOrNull { it.produce.id == brew.herb.id } }
    }

    /**
     * Plans the next trip with the seeds the bot owns, or returns `null` while all patches grow or there is nothing to do
     * on them. A dead patch alone is no reason to go without a seed for it.
     */
    fun plan(bot: Bot, duration: Duration = LONGEST): FarmingBotScript? {
        val level = minOf(bot.farming.level, bot.farming.staticLevel)
        if (level < HerbSeed.GUAM.level || duration <= Duration.ZERO || !BotHerbFarmer.mayStartTrip(bot)) return null
        val patches = due(bot)
        if (patches.isEmpty()) return null
        val seeds = seeds(level, patches.values.count { !it.diseased },
            owned = { BotFarmingActionHandler.stock(bot, it.seedId).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
            asked = { asked(bot, it) }).iterator()
        val visits = route(bot.position, patches.keys).mapNotNull { location ->
            val patch = patches.getValue(location)
            val seed = if (patch.diseased || !seeds.hasNext()) 0 else seeds.next().seedId
            Visit(location, seed).takeIf { seed > 0 || patch.diseased || patch.harvestReady() }
        }
        val first = visits.firstOrNull() ?: return null
        return FarmingBotScript(bot, first.location, first.seedId, minOf(duration, LONGEST),
            replantTrees = bot.preferences.canChooseActivity(BotActivity.TRAINING_SKILLS),
            nearbyVisits = visits.drop(1), herbRun = true).takeIf { it.canPrepare() }
    }

    /**
     * The reachable patches that a trip starting now would work on.
     */
    fun due(bot: Bot): Map<HerbPatchLocation, FarmingPatch> {
        Farming.update(bot)
        val patches = Farming.patches(bot)
        return due(PATCHES.filter { reachable(bot, FarmingBotScript.SITES.getValue(it)) }
            .associateWith(patches::getValue))
    }

    /**
     * Leaves out growing patches. The whole trip waits if one of them is ripe after the next growth cycle, or if most of
     * them still grow, so that the patches keep a common rhythm. Only a diseased herb cannot wait.
     */
    internal fun <T> due(patches: Map<T, FarmingPatch>): Map<T, FarmingPatch> {
        val (growing, open) = patches.entries.partition { it.value.isGrowing() }
        val urgent = open.any { it.value.diseased }
        if (!urgent && (open.size < growing.size || growing.any { (_, patch) -> patch.crop!!.stages - patch.stage <= 1 }))
            return emptyMap()
        return open.associate { it.key to it.value }
    }

    /**
     * Chooses a seed for each patch: ranarr first, then what brewers are asking for, then the herbs they usually need.
     * Everything else the bot knows how to plant comes last, the highest level first.
     *
     * @param count How many patches there are to sow.
     * @param owned How many of a seed the bot owns.
     * @param asked How many herbs of this kind brewers in the markets ask for.
     */
    internal fun seeds(level: Int, count: Int, owned: (HerbSeed) -> Int, asked: (HerbSeed) -> Int): List<HerbSeed> {
        val chosen = ArrayList<HerbSeed>(count)
        for (seed in ranked(level, asked)) {
            if (chosen.size >= count) break
            repeat(minOf(count - chosen.size, owned(seed))) { chosen += seed }
        }
        return chosen
    }

    /**
     * Every herb that can be planted at [level], the most useful one first.
     */
    internal fun ranked(level: Int, asked: (HerbSeed) -> Int = { 0 }): List<HerbSeed> {
        val demand = HerbSeed.entries.filter { it.level <= level }.associateWith(asked)
        return demand.keys.sortedWith(compareByDescending<HerbSeed> { it == HerbSeed.RANARR }
            .thenByDescending { demand.getValue(it) }
            .thenBy { brewed.indexOf(it).let { place -> if (place < 0) brewed.size else place } }
            .thenByDescending { it.level })
    }

    /**
     * Visits the nearest patch first and goes on to the one nearest to that.
     */
    internal fun route(start: Position, locations: Collection<HerbPatchLocation>): List<HerbPatchLocation> {
        val left = locations.toMutableList()
        val route = ArrayList<HerbPatchLocation>(left.size)
        var from = start
        while (left.isNotEmpty()) {
            val next = left.minByOrNull { FarmingBotScript.SITES.getValue(it).inside.computeLongestDistance(from) }!!
            left -= next
            route += next
            from = FarmingBotScript.SITES.getValue(next).inside
        }
        return route
    }

    private fun reachable(bot: Bot, zone: SubZone): Boolean = zone.entryBlocker(bot) == null &&
        !bot.findsDangerous(zone) && bot.recentEscape?.avoids(zone) != true

    private fun asked(bot: Bot, seed: HerbSeed): Int {
        val grimy = seed.produce.id
        val clean = Herb.UNID_TO_HERB[grimy]?.identified
        return listOfNotNull(grimy, clean).sumOf { id -> NativeOutputDemand.depth(bot, id).maxOfOrNull { it.quantity } ?: 0 }
    }
}
