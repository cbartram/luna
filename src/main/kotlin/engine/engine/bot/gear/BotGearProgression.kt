package engine.bot.gear

import api.bot.action.BotExchangeStock
import api.attr.Attr
import api.bot.action.BotShopClaims
import api.attr.getValue
import api.attr.setValue
import api.bot.action.trading.BotExchangeSelling
import api.bot.action.trading.BotSavingGoal
import api.bot.action.trading.BotGearDemand
import api.bot.action.trading.BotTradeIntentions
import api.bot.script.BotScript
import api.predef.*
import api.predef.ext.totalItemAmount
import com.google.common.collect.ImmutableSet
import engine.controllers.Controllers.inWilderness
import game.bot.scripts.NpcCombatScript
import game.bot.scripts.trading.ObtainGearBotScript
import game.bot.scripts.trading.TradeBotScript
import io.luna.game.model.def.WantedItemDefinition
import io.luna.game.model.def.WantedItemDefinition.WantedItemPriority
import io.luna.game.model.def.WantedItemDefinition.WantedItemTag
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.Skill
import io.luna.game.model.mob.bot.Bot
import io.luna.game.model.mob.bot.brain.BotActivity

/**
 * Reviews equipment unlocks every two permanent skill levels and queues useful upgrades for acquisition.
 * The shared unlock index limits reviews to thresholds crossed since the previous review.
 *
 * @author lare96
 */
object BotGearProgression {

    /**
     * The last reviewed level of each skill, held only for the current bot session.
     */
    private val Bot.reviewedGearLevels by Attr.map<Int, Int>()
    private val nextEquipmentVisit = Attr.long()

    /** When a bot that found no way to buy its goal piece looks for one again. */
    private var Bot.nextGoalTry by Attr.long()

    /** The item that the last errand went for, and until when items are left alone that a visit did not get. */
    private var Bot.lastErrandItem by Attr.int()
    private val Bot.emptyVisits by Attr.map<Int, Long>()

    private const val EMPTY_VISIT_PAUSE = 2 * 60 * 60_000L

    /** How long an item waits after the first purchase of it that failed at a shop. */
    private const val FAILED_PURCHASE_PAUSE = 10 * 60_000L

    /** How long it waits after the second one. From the third on it waits as after an empty visit. */
    private const val SECOND_PURCHASE_PAUSE = 30 * 60_000L

    /** How many purchases of an item have failed at a shop since the bot last got one. */
    private val Bot.failedPurchases by Attr.map<Int, Int>()

    /** If a visit came back without the item lately. */
    fun paused(bot: Bot, id: Int, now: Long = System.currentTimeMillis()): Boolean =
        (bot.emptyVisits[id] ?: 0L) > now

    /**
     * Leaves an item alone for some hours after a visit came back without it.
     */
    fun emptyVisit(bot: Bot, id: Int, reason: String, now: Long = System.currentTimeMillis(),
                   pause: Long = EMPTY_VISIT_PAUSE) {
        bot.emptyVisits[id] = now + pause
        bot.log("Gear errand came back without item $id: $reason.")
    }

    /**
     * A shop had the item and the purchase failed all the same, which mostly passes, so the bot tries again soon, and
     * waits longer each time. A saving goal stays through all of this.
     */
    fun failedPurchase(bot: Bot, id: Int, now: Long = System.currentTimeMillis()) {
        val pause = when (bot.failedPurchases.merge(id, 1, Int::plus)) {
            1 -> FAILED_PURCHASE_PAUSE
            2 -> SECOND_PURCHASE_PAUSE
            else -> EMPTY_VISIT_PAUSE
        }
        emptyVisit(bot, id, "the purchase at the shop failed", now, pause)
    }

    /** A purchase at a shop worked, so earlier failures no longer count. */
    fun purchased(bot: Bot, id: Int) {
        bot.failedPurchases.remove(id)
        BotSavingGoal.bought(bot)
    }

    /**
     * Weapons first and then by item id, starting behind the one that the last errand went for, so that every piece gets
     * a turn. A saving goal that the bot can pay for comes before all others, but not twice in a row.
     */
    internal fun turns(ids: Collection<Int>, last: Int, goal: Int?): List<Int> {
        fun place(id: Int) =
            (if (BotGearSelector.ALL_GEAR_IDS.value[id]?.index == Equipment.WEAPON) 0 else 100_000) + id
        val sorted = ids.sortedBy(::place)
        val (behind, before) = sorted.partition { last > 0 && place(it) > place(last) }
        val ordered = behind + before
        return if (goal == null || goal == last || goal !in ordered) ordered else listOf(goal) + (ordered - goal)
    }

    /**
     * The errand for the saving goal of a bot that can pay for it, whatever the bot would do next. It shares the
     * cooldown of [activityErrand].
     */
    @JvmStatic
    fun goalErrand(bot: Bot): BotScript? = if (bot.scriptStack.size() > 0) null else errandForGoal(bot)

    /**
     * Sends a bot from a bank stop of [current] to buy the goal piece that it can pay for, and [current] goes on
     * afterwards. A long session thus does not keep the bot from its goal. Returns if the errand was queued.
     */
    fun goalStop(bot: Bot, current: BotScript): Boolean {
        // A script that trades or shops is an errand of its own, and one that is not at the head is paused. A boss
        // party waits for each of its members, so none of them leaves it to shop.
        if (bot.scriptStack.current() !== current || bot.scriptStack.scripts.any {
                it is TradeBotScript || it is ObtainGearBotScript ||
                    it is NpcCombatScript && (it.groupBoss || it.outingMembership != null)
            }) return false
        val errand = errandForGoal(bot) ?: return false
        bot.scriptStack.pushHead(errand)
        return true
    }

    private fun errandForGoal(bot: Bot): BotScript? {
        if (bot.preferences.isSkiller || bot.isTemporary || bot.isEventBot || bot.inWilderness() ||
            !BotScript.ActionSafety.NON_COMBAT.allows(bot)) return null
        val now = System.currentTimeMillis()
        val attrs = bot.attributes()
        if (now < bot.nextGoalTry || attrs.has(nextEquipmentVisit.attr) && now < attrs[nextEquipmentVisit.attr]) return null
        val saving = BotSavingGoal.review(bot, now) ?: return null
        // While the goal is out of reach, the bot may buy a stopgap from a small part of its coins.
        val stopgap = if (saving.price > BotSavingGoal.funds(bot)) BotSavingGoal.stopgap(bot) ?: return null else null
        val goal = stopgap ?: saving
        val id = goal.itemId
        val funds = BotSavingGoal.spendingLimit(bot, id)
        if (goal.price > funds || paused(bot, id, now) || !BotGearDemand.usableNow(bot, id) ||
            BotExchangeStock.lower(bot, id, 1) < 1 || BotExchangeSelling.leavingSoon(bot, now)) return null
        val budget = funds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val shop = BotShopClaims.quote(bot, id, 1)
        val errand = if (shop != null && shop.maximumUnitPrice <= funds) {
            BotShopClaims.claim(bot, id, 1)
            ObtainGearBotScript(bot, listOf(id), 1)
        }
            // A stopgap comes from a shop only, for it is not worth a wait at the desks.
            else if (stopgap != null) null
            else TradeBotScript.buySpecific(bot, id, 1, now + 120_000L, maximumCoins = budget)
        if (errand != null) {
            attrs[nextEquipmentVisit.attr] = now + 10 * 60_000L
            bot.lastErrandItem = id
            bot.log(if (stopgap == null) "Saving goal can be paid: going to buy item $id."
                else "Buying item $id for the time until the goal can be paid.")
        } else {
            // Nobody sells it just now, which is not worth asking at every turn.
            bot.nextGoalTry = now + 10 * 60_000L
        }
        return errand
    }

    /**
     * Schedules one attainable upgrade or a requested spare before a normal combat activity.
     * The cooldown applies to unsuccessful visits as well; an unavailable upgrade cannot starve gameplay.
     */
    fun activityErrand(bot: Bot): BotScript? {
        if (bot.preferences.isSkiller || bot.isTemporary || bot.isEventBot || bot.inWilderness() ||
            bot.scriptStack.size() > 0 || !BotScript.ActionSafety.NON_COMBAT.allows(bot)) return null
        val now = System.currentTimeMillis()
        val attrs = bot.attributes()
        if (attrs.has(nextEquipmentVisit.attr) && now < attrs[nextEquipmentVisit.attr]) return null
        attrs[nextEquipmentVisit.attr] = now + 10 * 60_000L
        RangedEquipmentUpkeep.select(bot)?.let { return it }
        val targets = BotTradeIntentions.generatedEquipmentTargets(bot)
            .filter { BotGearDemand.forItem(bot, it)?.key?.startsWith("gear:") == true }
            .associateWith { 1 }.toMutableMap()
        for (id in BotTradeIntentions.supplyDemandIds(bot, now)) {
            val gear = BotGearSelector.ALL_GEAR_IDS.value[id] ?: continue
            if (gear.index !in setOf(Equipment.WEAPON, Equipment.CHEST, Equipment.LEGS, Equipment.SHIELD,
                    Equipment.AMULET, Equipment.HEAD) || itemDef(id).isStackable) continue
            val target = BotTradeIntentions.supplyDemand(bot, id, now)?.target ?: continue
            if (target in 1..2 && bot.totalItemAmount(id) < target) targets.merge(id, target, ::maxOf)
        }
        val goal = BotSavingGoal.review(bot, now)
        val funds = if (goal == null) 0L else BotSavingGoal.funds(bot)
        val affordable = goal?.takeIf { it.price <= funds }
        if (affordable != null) targets.putIfAbsent(affordable.itemId, 1)
        val allowance = BotGearDemand.equipmentAllowance(bot)
        if (allowance <= 0 && affordable == null) return null
        bot.emptyVisits.values.removeIf { it <= now }
        for (id in turns(targets.keys, bot.lastErrandItem, affordable?.itemId)) {
            val target = targets.getValue(id)
            if (id in bot.emptyVisits || BotSavingGoal.delays(bot, id, bot.world.economy.getPrice(id))) continue
            val budget = if (id == goal?.itemId) funds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else allowance
            // What the errand would buy is lowered by what is on its way from the Grand Exchange.
            val needed = BotExchangeStock.lower(bot, id, target)
            if (bot.totalItemAmount(id) >= needed || !BotGearDemand.usableNow(bot, id)) continue
            val missing = needed - bot.totalItemAmount(id)
            val ceiling = minOf(budget.toLong(), BotGearDemand.priceCeiling(bot, id))
            if (ceiling <= 0) continue
            val shop = BotShopClaims.quote(bot, id, missing)
            if (shop != null && shop.quantity >= missing && shop.maximumUnitPrice <= ceiling &&
                shop.totalCoins <= budget) {
                bot.lastErrandItem = id
                BotShopClaims.claim(bot, id, missing)
                return ObtainGearBotScript(bot, listOf(id), target)
            }
            TradeBotScript.buySpecific(bot, id, needed, now + 120_000L, maximumCoins = budget)?.let {
                bot.lastErrandItem = id
                return it
            }
        }
        return null
    }

    /**
     * Progression requests and the subset created here, so superseded temporary wants can be removed safely.
     */
    private val Bot.progressionGear by Attr.hashSet<Int>()
    private val Bot.createdGearWants by Attr.hashSet<Int>()

    /**
     * Responds to permanent level gains. Intelligent bots reliably notice upgrades; other bots notice
     * them with a probability equal to their intelligence. Very intelligent shoppers arrange an errand.
     */
    fun onLevelUp(bot: Bot, skillId: Int, oldLevel: Int, newLevel: Int) {
        val levels = reviewLevels(bot, skillId, oldLevel, newLevel) ?: return
        if (skillId != Skill.RANGED && !bot.personality.isIntelligent && !rand(bot.personality.intelligence)) return
        val upgrades = BotGearUnlocks.find(bot, skillId, levels.first - 1, levels.last)
        requestUpgrades(bot, skillId, upgrades)
    }

    /**
     * Accumulates skipped thresholds, flushes the final level at 99, and suppresses repeated queued events.
     * A first review also covers the preceding odd level when the bot logged in midway through an interval.
     */
    internal fun reviewLevels(bot: Bot, skillId: Int, oldLevel: Int, newLevel: Int): IntRange? {
        if (newLevel <= oldLevel) return null
        val reviewed = bot.reviewedGearLevels
        val previous = reviewed.getOrPut(skillId) { maxOf(1, oldLevel - oldLevel % 2) }
        if (newLevel <= previous || newLevel - previous < 2 && newLevel < 99) return null
        reviewed[skillId] = newLevel
        return previous + 1..newLevel
    }

    /**
     * Promotes missing upgrades to urgent wants while retaining existing quantities and stock metadata.
     * Repeated level gains merge into one queued shopping basket rather than adding duplicate errands.
     */
    internal fun requestUpgrades(bot: Bot, skillId: Int, upgrades: Set<Int>) {
        if (upgrades.isEmpty() && bot.progressionGear.isEmpty()) return
        val useful = refreshUpgrades(bot, bot.progressionGear + upgrades)
        for (id in useful.intersect(upgrades)) {
            val current = bot.preferences.getWantedItem(id)
            if (current == null) bot.createdGearWants.add(id)
            val tag = when {
                !Skill.isCombatSkill(skillId) -> WantedItemTag.TOOL
                equipDef(id).index == Equipment.WEAPON -> WantedItemTag.WEAPON
                else -> WantedItemTag.COMBAT_EQUIPMENT
            }
            bot.preferences.addWantedItem(WantedItemDefinition(id, current?.min ?: -1,
                maxOf(1, current?.target ?: 1), current?.skill ?: -1, current?.maxLevel ?: -1,
                WantedItemPriority.URGENT,
                ImmutableSet.builder<WantedItemTag>().addAll(current?.tags ?: emptySet()).add(tag).build()))
        }
        if (bot.personality.intelligence < 0.85 || !bot.preferences.likesActivity(BotActivity.MERCHANTING)) return
        val queued = bot.scriptStack.scripts.filterIsInstance<ObtainGearBotScript>()
            .firstOrNull { !it.isFinished() && !it.isTerminated() }
        if (queued != null) {
            queued.replace(useful)
        } else if (upgrades.isNotEmpty() && useful.isNotEmpty()) {
            bot.scriptStack.softPushHead(ObtainGearBotScript(bot, useful))
        }
    }

    /**
     * Reconciles progression requests with current ownership, removing only temporary wants created here.
     * Called again when an errand starts so independently acquired upgrades also retire obsolete requests.
     */
    internal fun refreshUpgrades(bot: Bot, candidates: Collection<Int>): Set<Int> {
        val pending = bot.progressionGear
        val useful = BotGearUnlocks.bestUpgrades(bot, pending + candidates)
        for (id in pending - useful) {
            val current = bot.preferences.getWantedItem(id)
            if (id in bot.createdGearWants && current?.min == -1 && current.target == 1) {
                bot.preferences.removeTemporaryWantedItem(id)
            }
            bot.createdGearWants.remove(id)
        }
        pending.clear()
        pending.addAll(useful)
        return useful.intersect(candidates.toSet())
    }
}
