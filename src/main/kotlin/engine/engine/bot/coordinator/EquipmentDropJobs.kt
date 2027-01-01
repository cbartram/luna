package engine.bot.coordinator

import api.bot.action.BotCombatActionHandler
import api.bot.action.BotPyramidTravel
import api.bot.action.CombatLoadout
import api.bot.isRealBot
import api.bot.script.BotScript.ActionSafety
import api.bot.action.trading.BotExchangeOrders
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotTradeIntentions
import api.bot.action.trading.BotTradeManager
import api.bot.action.trading.BotTradePurpose
import api.bot.action.trading.NativeOutputDemand
import api.bot.script.EquipmentDropPlan
import api.bot.zone.SubZone
import api.predef.equipDef
import api.predef.ext.totalItemAmount
import api.predef.SKILL_MAGIC
import api.predef.prayer
import api.predef.slayer
import api.predef.strength
import com.google.common.collect.ImmutableSetMultimap
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import engine.combat.prayer.CombatPrayer
import engine.controllers.Controllers.inWilderness
import game.bot.scripts.AncientStaffHuntBotScript
import game.bot.scripts.NpcDropGatheringScript
import game.bot.scripts.combat.npc.CampRules
import game.bot.scripts.combat.npc.SlayerKit
import game.player.item.consume.food.Food
import game.npc.spawn.shantayPass.ShantayPass
import io.luna.game.model.EntityState
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Npc
import io.luna.game.model.mob.bot.Bot
import io.luna.game.task.Task
import io.luna.util.RandomUtils
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.time.Duration.Companion.milliseconds

/**
 * Admits one optional genuine equipment supplier per reviewed camp using owned kits and finite physical supplies.
 * Personal needs remain distinct from funded resale; an unbacked wish or expected rare drop is never spendable cash.
 * All state belongs to the game thread and leases recover at the saved absolute trip deadline.
 *
 * @author lare96
 */
internal object EquipmentDropJobs {

    /** The ticks of one trip, which the worth of a hunt is spread over. */
    private const val TRIP_TICKS = 1_000.0

    private const val TICK_MILLIS = 600L

    /** The time that the sale after a hunt takes. */
    private const val SALE_MILLIS = 10 * 60_000L

    /**
     * A camp reservation limits added supplier activity without reserving native NPCs from other players.
     *
     * @property desks Whether the hunt is for buy offers of the exchange, which share a camp.
     *
     * @author lare96
     */
    private data class Lease(val owner: String, val until: Long, val zone: SubZone, val npcIds: Set<Int>,
                             val desks: Boolean)

    /** The camp reservations, by the identity of their plan. */
    private val leases = HashMap<String, Lease>()
    private val active = IdentityHashMap<Bot, NpcDropGatheringScript>()
    private val watchdogs = IdentityHashMap<Bot, Task>()
    private const val ICE_QUEEN_GUARD = 145

    /**
     * Books a personal first-copy hunt after the calling coordinator's roll.
     */
    fun ancientStaffCandidate(bot: Bot): AncientStaffHuntBotScript? {
        if (!ancientStaffEligible(bot) || bot.totalItemAmount(EquipmentDropSources.ANCIENT_STAFF) != 0 ||
            bot.inWilderness() || !ActionSafety.NON_COMBAT.allows(bot) || !BotPyramidTravel.canSupplyPass(bot)) return null
        return candidate(bot, System.currentTimeMillis(), personalOnly = true,
            ancientStaffOnly = true) as? AncientStaffHuntBotScript
    }

    private fun ancientStaffEligible(bot: Bot): Boolean =
        bot.isRealBot() && !bot.isConnectedPlayer && !bot.isTemporary && !bot.client.isPendingLogout &&
            bot.state == EntityState.ACTIVE && !bot.preferences.isSkiller &&
            BotCombatActionHandler.canUseAncients(bot) && BotCombatActionHandler.mayGainExperience(bot, SKILL_MAGIC) &&
            equipDef(EquipmentDropSources.ANCIENT_STAFF).meetsAllRequirements(bot)

    /**
     * Admission checks a small prebuilt source list at an ordinary activity boundary, never scanning player holdings.
     */
    fun candidate(bot: Bot, now: Long = System.currentTimeMillis(), personalOnly: Boolean = false): NpcDropGatheringScript? =
        candidate(bot, now, personalOnly, ancientStaffOnly = false)

    /** A hunt for what others offer to buy, and none for an item that the bot wants itself. */
    fun customerHunt(bot: Bot, now: Long = System.currentTimeMillis()): NpcDropGatheringScript? =
        candidate(bot, now, personalOnly = false, ancientStaffOnly = false, customerOnly = true)

    /** A hunt that the bot could start, with what it brings in coins a tick. */
    private class Offer(val source: EquipmentDropSources.Source, val plan: () -> EquipmentDropPlan, val rate: Double)

    /**
     * What the best hunt for buy offers of the exchange brings in coins a tick, or `null` if the bot has none. It books
     * nothing.
     */
    fun customerRate(bot: Bot, now: Long = System.currentTimeMillis()): Double? {
        if (bot.preferences.isSkiller || !bot.isAlive || bot.combat.inCombat()) return null
        expire(now)
        return offers(bot, now, personalOnly = false, ancientStaffOnly = false, customerOnly = true) { null }
            .second.maxOfOrNull { it.rate }
    }

    private fun candidate(bot: Bot, now: Long, personalOnly: Boolean,
                          ancientStaffOnly: Boolean, customerOnly: Boolean = false): NpcDropGatheringScript? {
        if (bot.preferences.isSkiller || !bot.isAlive || bot.combat.inCombat()) return null
        expire(now)
        val (started, desk) = offers(bot, now, personalOnly, ancientStaffOnly, customerOnly) {
            start(bot, it, now, ancientStaffOnly)
        }
        if (started != null) return started
        // Hunts for the desks are drawn by what they bring, so bots do not all take the same one.
        val left = desk.associateWithTo(LinkedHashMap()) { it.rate }
        while (left.isNotEmpty()) {
            val offer = RandomUtils.weightedRoll(left) ?: break
            start(bot, offer, now, ancientStaffOnly)?.let { return it }
            left.remove(offer)
        }
        return null
    }

    /** The ticks of the way to a camp and back for a bot that runs, by its entrance when it lies below ground. */
    private fun wayTicks(bot: Bot, zone: SubZone): Int {
        val to = zone.entrance(bot) ?: zone.inside
        // Dungeons lie 6,400 squares south of the ground above them, which is no way to walk.
        return maxOf(abs(bot.position.x - to.x), abs(bot.position.y % 6400 - to.y % 6400))
    }

    private fun start(bot: Bot, offer: Offer, now: Long, ancientStaffOnly: Boolean): NpcDropGatheringScript? {
        val source = offer.source
        val plan = offer.plan()
        if (!acquire(bot, plan, source, now)) return null
        if (ancientStaffOnly) return AncientStaffHuntBotScript(bot, plan)
        val names = ImmutableSetMultimap.builder<SubZone, String>()
            .putAll(source.zone, source.names).build()
        return NpcDropGatheringScript(bot, source.itemId, plan.stockTarget,
            (plan.deadline - now).milliseconds, mutableListOf(source.zone), names,
            sellOnCompletion = !plan.personal, equipmentPlan = plan, monsterRequirement = source.monster)
    }

    /**
     * Looks through the sources. Hunts for the bot itself, and for those who buy by hand, go to [first] in turn, and
     * the first that it starts ends the look. Hunts for buy offers of the exchange are gathered with their worth.
     */
    private fun offers(bot: Bot, now: Long, personalOnly: Boolean, ancientStaffOnly: Boolean, customerOnly: Boolean,
                       first: (Offer) -> NpcDropGatheringScript?): Pair<NpcDropGatheringScript?, List<Offer>> {
        val desk = ArrayList<Offer>()
        val personalTargets = BotTradeIntentions.generatedEquipmentAspirations(bot)
        val retained = BotTradeIntentions.retainedStock(bot)
        val purse = bot.totalItemAmount(995).toLong()
        val allowance = (BotTradeManager.transferableAmount(bot, 995).toDouble() *
            BotTradeIntentions.budgetFraction(bot, BotTradePurpose.BUY)).toLong()
        val candidates = EquipmentDropSources.all()
            .filter { (it.itemId == EquipmentDropSources.ANCIENT_STAFF) == ancientStaffOnly }
            // Taken out before the shuffle, so a closed exchange leaves the random draws as they are.
            .filter { !it.ordersOnly || NativeOutputDemand.orders(bot, it.itemId) != null }
            .shuffled().sortedByDescending { it.itemId in personalTargets }
        for (source in candidates) {
            if (!room(source, NativeOutputDemand.orders(bot, source.itemId) != null)) continue
            val owned = bot.totalItemAmount(source.itemId)
            if (owned == Int.MAX_VALUE) continue
            val personal = when {
                ancientStaffOnly -> true
                source.itemId == EquipmentDropSources.ICE_GLOVES -> owned == 0
                else -> source.itemId in personalTargets ||
                    BotTradeIntentions.hasUnmetPersonalSupplyDemand(bot, source.itemId)
            }
            if (personalOnly && !personal || (customerOnly || source.ordersOnly) && personal ||
                source.itemId == EquipmentDropSources.ICE_GLOVES && !personal) continue
            val atDesks = !personal && NativeOutputDemand.orders(bot, source.itemId) != null
            // For buy offers the rule of all work for them holds: a bot that likes to wear the item and has none does
            // not go. Who buys by hand only gets what the bot would not keep as its first piece.
            val reserve = if (atDesks) OrderOutings.kept(bot, source.itemId) else maxOf(retained[source.itemId] ?: 0,
                if (BotTradeIntentions.wouldRetainFirstEquipment(bot, source.itemId)) 1 else 0)
            if (!personal && owned != reserve) continue
            if (atDesks && !BotExchangeOrders.canSell(bot, source.itemId)) continue
            val loadout = loadout(bot, source) ?: continue
            if (!personal && loadout.gear.filterNotNull().any {
                    game.item.degradable.DegradableEquipmentHandler.getDegradable(it) != null ||
                        it in setOf(2550, 2570)
                }) continue
            val carriedFood = bot.inventory.filterNotNull().filter { it.id in Food.ID_TO_FOOD }.map { it.id }.distinct()
            if (carriedFood.size > 1) continue
            val food = Food.ID_TO_FOOD.values.distinctBy { it.id }.filter {
                (carriedFood.isEmpty() || it.id == carriedFood.single()) &&
                it.heal >= source.minimumFoodHeal && bot.totalItemAmount(it.id) >= source.minimumFoodCount
            }.minByOrNull { it.heal } ?: continue
            val foodCount = minOf(20, bot.totalItemAmount(food.id))
            // Customer hunts account for consumed food using a conservative guide price.
            val price = if (personal) 0L else bot.world.economy.getPrice(food.id).coerceAtLeast(1L)
            val travelCoins = when (source.zone) {
                SubZone.BRIMHAVEN_DUNGEON_FIRE_GIANTS -> 875L
                SubZone.JALDRAOCHT_PYRAMID_MUMMIES -> if (bot.totalItemAmount(ShantayPass.PASS) == 0)
                    BotPyramidTravel.PASS_BUDGET.toLong() else 0L
                else -> 0L
            }
            if (travelCoins > allowance) continue
            if (!atDesks && price * foodCount + travelCoins > allowance) continue
            var minimumBid = 0
            var supplies = foodCount
            var length = EquipmentDropPlan.TRIP_MILLIS
            var rate = 0.0
            if (!personal) {
                val asked = NativeOutputDemand.depth(bot, source.itemId, now).filter {
                    it.unitPrice in 1L..Int.MAX_VALUE.toLong()
                }
                val bid = asked.firstOrNull() ?: continue
                // Food goes only into what would still pay without the offers, which can be gone on arrival.
                val wanted = NativeOutputDemand.huntPrice(bot, source.itemId, bid.unitPrice)
                if (atDesks) {
                    val trip = HuntValue.trip(bot, source, loadout, wanted, food.heal, foodCount) ?: continue
                    // A bot that would run out of food within one trip stays away.
                    if (trip.bites > foodCount) continue
                    val cost = price * ceil(trip.bites * trip.share).toLong() + travelCoins
                    if (cost > allowance || trip.coins <= cost + 500.0) continue
                    val way = wayTicks(bot, source.zone)
                    rate = (trip.coins - cost) / (TRIP_TICKS * trip.share + way)
                    // A bot that stays long enough goes on for a few trips while the offers stand.
                    if (!BotExchangeSelling.leavingSoon(bot,
                            now + way * TICK_MILLIS + EquipmentDropPlan.MAX_MILLIS + SALE_MILLIS)) {
                        length = EquipmentDropPlan.MAX_MILLIS
                        supplies = minOf(bot.totalItemAmount(food.id),
                            maxOf(foodCount, trip.bites * EquipmentDropPlan.TRIPS), 20 * EquipmentDropPlan.TRIPS)
                    }
                } else {
                    val averageHit = maxOf(1.0, bot.strength.level / 16.0)
                    val ticks = ceil(source.hitpoints / averageHit) * 4.0 + 12.0
                    val kills = minOf(EquipmentDropPlan.TRIP_KILLS, (900.0 / ticks).toInt()).coerceAtLeast(1)
                    val expected = (1.0 - (1.0 - source.chance).pow(kills)) * wanted
                    if (expected <= price * foodCount + travelCoins + 500L) continue
                }
                // Hunters that share a camp take the best offers between them, so each goes on while any of the
                // offers that counted at its choice is left for it.
                minimumBid = (if (atDesks) asked.last() else bid).unitPrice.toInt()
            }
            val supplyCount = supplies
            val duration = length
            // A hunt for the desks has its time from the arrival.
            val longest = if (atDesks) duration + EquipmentDropPlan.MAX_WAY_MILLIS else duration
            val offer = Offer(source, {
                EquipmentDropPlan(source.key, source.itemId, personal, owned,
                    now + longest, allowance, mapOf(food.id to supplyCount),
                    mapOf(food.id to price), purse, lastOwned = mapOf(food.id to bot.totalItemAmount(food.id)),
                    startedAt = now, minimumBid = minimumBid, length = duration)
            }, rate)
            if (atDesks) desk.add(offer) else first(offer)?.let { return it to desk }
        }
        return null to desk
    }

    /**
     * Uses actual native capability and owned protection independently of any Slayer assignment the bot may hold. Asked
     * only while the bot picks a job for an item it wants for itself, so it also wants each travel tool of the source's
     * camp that it owns nowhere, and its errands get it ([CampRules.missingTravelTools]).
     */
    internal fun loadout(bot: Bot, source: EquipmentDropSources.Source): CombatLoadout? {
        if (!bot.isAlive || source.zone.entryBlocker(bot) != null ||
            CombatCoordinator.combatReadiness(bot, BotGearPurpose.MELEE) < source.minimumReadiness ||
            source.monster?.let { bot.slayer.level < it.level } == true ||
            !CampRules.suppliesOwned(bot, source.zone)) return null
        val selected = SlayerKit.loadout(bot, BotGearPurpose.MELEE, source.monster,
            nativeRules = true) ?: return null
        val weapon = selected.gear[Equipment.WEAPON] ?: return null
        if (!bot.itemTracker.contains(weapon) ||
            CampRules.missingTravelTools(bot, source.zone, want = true).isNotEmpty()) return null
        if (source.zone == SubZone.JALDRAOCHT_PYRAMID_MUMMIES &&
            (!BotPyramidTravel.canSupplyPass(bot) || !mummyProtectionReady(bot, selected))) return null
        return selected
    }

    /**
     * The pyramid mummies can hit 24. Bring armour for both body slots or usable melee protection.
     */
    private fun mummyProtectionReady(bot: Bot, loadout: CombatLoadout): Boolean {
        if (bot.prayer.staticLevel >= CombatPrayer.PROTECT_FROM_MELEE.level && bot.prayer.level > 0) return true
        return listOf(Equipment.CHEST, Equipment.LEGS).all { slot ->
            val id = loadout.gear[slot] ?: return@all false
            val armour = equipDef(id)
            armour.getBonus(Equipment.EquipmentBonus.STAB_DEFENCE.index) > 0 &&
                armour.getBonus(Equipment.EquipmentBonus.SLASH_DEFENCE.index) > 0 &&
                armour.getBonus(Equipment.EquipmentBonus.CRUSH_DEFENCE.index) > 0
        }
    }

    fun acquire(bot: Bot, plan: EquipmentDropPlan, source: EquipmentDropSources.Source,
                now: Long = System.currentTimeMillis()): Boolean {
        expire(now)
        if (plan.ended || now >= plan.deadline ||
            plan.deadline - now > EquipmentDropPlan.MAX_MILLIS + EquipmentDropPlan.MAX_WAY_MILLIS ||
            plan.sourceKey != source.key || plan.itemId != source.itemId) return false
        val owner = bot.username.orEmpty()
        val desks = !plan.personal && NativeOutputDemand.orders(bot, plan.itemId) != null
        val current = leases[plan.identity]
        if (current != null && current.owner != owner || !room(source, desks, plan.identity)) return false
        if (!plan.personal && !NativeOutputDemand.reserve(bot, plan.identity,
                mapOf(plan.itemId to 1L), plan.deadline, mapOf(plan.itemId to plan.minimumBid.toLong()))) return false
        leases[plan.identity] = Lease(owner, plan.deadline, source.zone, source.npcIds, desks)
        return true
    }

    /**
     * If the camp of [source] has room for one more hunt. Hunts for buy offers of the exchange share it, as many as its
     * monsters feed ([EquipmentDropSources.Source.hunters]). Any other hunt has its zone to itself.
     *
     * @param plan The identity of the hunt that asks, which does not count.
     */
    private fun room(source: EquipmentDropSources.Source, desks: Boolean, plan: String? = null): Boolean {
        val here = leases.filter { it.key != plan && it.value.zone == source.zone }.values
        if (!desks) return here.isEmpty()
        val camp = here.filter { lease -> lease.npcIds.any { it in source.npcIds } }
        return camp.all { it.desks } && camp.size < source.hunters
    }

    /** How many hunts hold a place at the camp of [source]. */
    fun hunters(source: EquipmentDropSources.Source): Int = leases.values.count { lease ->
        lease.zone == source.zone && lease.npcIds.any { it in source.npcIds }
    }

    /** If the bot is on a hunt for buy offers of the exchange, which parties of bots do not call it away from. */
    fun huntingForOffer(bot: Bot): Boolean = active[bot]?.equipmentPlan?.personal == false

    fun attach(bot: Bot, script: NpcDropGatheringScript) {
        active[bot] = script
        watchdogs.remove(bot)?.cancel()
        val plan = script.equipmentPlan ?: return
        val watchdog = object : Task(1) {
            override fun execute() {
                if (active[bot] !== script) {
                    if (watchdogs[bot] === this) watchdogs.remove(bot)
                    cancel()
                    return
                }
                script.observeEquipmentSupplies()
                if (System.currentTimeMillis() >= plan.deadline || !bot.isAlive || plan.exposure > plan.maximumCoins) {
                    plan.end()
                    script.stopEquipmentCombat()
                    release(bot, plan)
                    script.stop()
                } else if (script.isPaused()) release(bot, plan)
            }
        }
        watchdogs[bot] = watchdog
        bot.world.schedule(watchdog)
    }

    fun release(bot: Bot, plan: EquipmentDropPlan) {
        if (leases[plan.identity]?.owner == bot.username.orEmpty()) leases.remove(plan.identity)
        if (!plan.personal) NativeOutputDemand.release(plan.identity)
        if (active[bot]?.equipmentPlan === plan) {
            active.remove(bot)
            watchdogs.remove(bot)?.cancel()
        }
    }

    fun valid(bot: Bot, plan: EquipmentDropPlan, now: Long = System.currentTimeMillis()): Boolean {
        val source = EquipmentDropSources.find(plan.sourceKey) ?: return false
        if (leases[plan.identity]?.let { it.owner == bot.username.orEmpty() && it.until > now } != true) return false
        val opponent = bot.combat.lastCombatWith
        val defendingAgainstGuard = source.zone == SubZone.ICE_QUEEN_LAIR && opponent is Npc &&
            opponent.id == ICE_QUEEN_GUARD && opponent.basePosition in source.zone.area
        // A hunt of several trips goes on after a monster of the way has been fought off.
        // The combat timer outlives an NPC's last-opponent reference and its delayed drop callback.
        val fightingOtherOpponent = bot.combat.inCombat() && opponent != null && !defendingAgainstGuard &&
            (opponent !is Npc || opponent.id !in source.npcIds && plan.maxKills == EquipmentDropPlan.TRIP_KILLS)
        if (!plan.mayContinue(now) || !bot.isAlive || tooHurt(bot, plan) || fightingOtherOpponent ||
            source.zone.entryBlocker(bot) != null ||
            CombatCoordinator.combatReadiness(bot, BotGearPurpose.MELEE) < source.minimumReadiness ||
            source.monster?.let { bot.slayer.level < it.level } == true) return false
        if (!plan.personal) {
            if (bot.equipment.filterNotNull().any { it.isDynamic ||
                    game.item.degradable.DegradableEquipmentHandler.getDegradable(it.id) != null ||
                    it.id in setOf(2550, 2570) }) return false
            return NativeOutputDemand.depth(bot, source.itemId, now, plan.identity).any {
                it.quantity > 0 && it.unitPrice >= plan.minimumBid
            }
        }
        if (source.itemId == EquipmentDropSources.ICE_GLOVES) return plan.startingStock == 0
        if (source.itemId == EquipmentDropSources.ANCIENT_STAFF) {
            return plan.startingStock == 0 && ancientStaffEligible(bot)
        }
        return source.itemId in BotTradeIntentions.generatedEquipmentAspirations(bot) ||
            BotTradeIntentions.hasUnmetPersonalSupplyDemand(bot, source.itemId) || bot.totalItemAmount(source.itemId) >= plan.stockTarget
    }

    /**
     * If the bot is too low on health to go on. A hunt of several trips goes on while the bot has food to eat, as other
     * combat does.
     */
    private fun tooHurt(bot: Bot, plan: EquipmentDropPlan): Boolean = bot.healthPercent < 35.0 &&
        (plan.maxKills == EquipmentDropPlan.TRIP_KILLS ||
            plan.supplies.keys.none { bot.inventory.computeAmountForId(it) > 0 })

    fun creditedKill(bot: Bot, npc: Npc) { active[bot]?.creditedEquipmentKill(npc) }

    fun death(bot: Bot) {
        val script = active[bot] ?: return
        val plan = script.equipmentPlan ?: return
        plan.end()
        script.stopEquipmentCombat()
        release(bot, plan)
        script.stop()
    }

    private fun expire(now: Long) {
        for ((bot, script) in active.toMap()) {
            val plan = script.equipmentPlan ?: continue
            if (plan.deadline <= now) {
                plan.end()
                script.stopEquipmentCombat()
                release(bot, plan)
                script.stop()
            }
        }
        leases.entries.removeIf { it.value.until <= now }
    }
}
