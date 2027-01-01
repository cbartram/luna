package engine.bot.coordinator

import api.bot.action.CombatLoadout
import api.bot.action.trading.NativeOutputDemand
import api.bot.combat.CampValue
import api.bot.combat.KillValue
import api.bot.script.AlchemyPolicy
import api.bot.script.AlchemyWorth
import api.bot.script.EquipmentDropPlan
import engine.bot.gear.BotGearPurpose
import game.player.item.consume.food.Food
import game.skill.magic.Rune
import game.skill.magic.lowHighAlch.AlchemyType
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.mob.bot.Bot
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow

/**
 * What one trip of a drop hunt is worth to a bot: the wanted item by its chance, the other drops that the trip is
 * likely to see ([KillValue.likely]) at prices that the bot can get, and the food that it is likely to eat.
 *
 * @author cbartram
 */
internal object HuntValue {

    private const val COINS = 995

    /** The ticks of a trip of ten minutes that are left for fighting. */
    private const val FIGHT_TICKS = 900.0

    /** Ticks to reach the next monster and pick up what the last one left. */
    private const val BETWEEN_KILLS = 10.0

    /** The least that a stack on the ground has to bring for a hunter to pick it up. */
    const val LEAST_LOOT = 20L

    /** The slots of a bag, and those that tools and coins of a hunter take beside its food. */
    private const val BAG = 28
    private const val OTHER_SLOTS = 2

    /**
     * @property kills The kills that a whole trip is likely to make.
     * @property expected Those until the wanted item drops or the trip is over, which ends the hunt.
     * @property coins What the drops of the expected kills are likely to bring.
     * @property bites The pieces of food that a whole trip is likely to eat.
     */
    data class Trip(val kills: Double, val expected: Double, val coins: Double, val bites: Int) {
        /** The part of a trip that the hunt is likely to last. */
        val share: Double get() = if (kills > 0.0) expected / kills else 1.0
    }

    /** Drops of one item at one price. */
    data class Drop(val price: Long, val units: Double, val stackable: Boolean)

    /**
     * @param foes The monsters of the place. Their loot leaves out the wanted item.
     * @param chance How likely one kill drops the wanted item.
     * @param wanted What the wanted item brings.
     * @param heal What one piece of food heals.
     * @param others How many others fight there, which share the monsters that come back.
     * @param loot What the other drops of so many kills bring to a bot that eats so many pieces of food.
     */
    fun trip(foes: List<CampValue.Foe>, chance: Double, wanted: Long, heal: Int, others: Int = 0,
             loot: ((Double, Int) -> Double)? = null): Trip? {
        val spawns = foes.sumOf { it.spawns }
        if (spawns <= 0) return null
        fun average(value: (CampValue.Foe) -> Double) = foes.sumOf { value(it) * it.spawns } / spawns
        val fight = average(CampValue::fightTicks)
        val grown = foes.sumOf { it.spawns * FIGHT_TICKS / (it.respawnTicks + CampValue.fightTicks(it)) }
        val kills = minOf(FIGHT_TICKS / (fight + BETWEEN_KILLS), grown / (others.coerceAtLeast(0) + 1),
            EquipmentDropPlan.TRIP_KILLS.toDouble())
        val taken = average { it.takenATick * CampValue.fightTicks(it) }
        val likely = chance.coerceIn(0.0, 1.0)
        val found = 1.0 - (1.0 - likely).pow(kills)
        val expected = if (likely > 0.0) min(kills, found / likely) else kills
        val bites = ceil(kills * taken / heal.coerceAtLeast(1)).toInt()
        val eaten = ceil(expected * taken / heal.coerceAtLeast(1)).toInt()
        val other = loot?.invoke(expected, eaten) ?: expected * average { it.loot }
        return Trip(kills, expected, other + found * wanted, bites)
    }

    /**
     * What [drops] bring to a bot with [slots] free: stacks whole, and of the rest the best ones that fit. A bot leaves
     * what brings less than [LEAST_LOOT].
     */
    fun carried(drops: List<Drop>, slots: Int): Double {
        var left = slots.coerceAtLeast(0).toDouble()
        return drops.sortedByDescending { it.price }.sumOf { drop ->
            if (drop.stackable) {
                (drop.price * drop.units).takeIf { it >= LEAST_LOOT } ?: 0.0
            } else if (drop.price < LEAST_LOOT) {
                0.0
            } else {
                val taken = min(left, drop.units)
                left -= taken
                drop.price * taken
            }
        }
    }

    /**
     * An open offer to buy, as far as it counts for a hunt.
     *
     * @property price What it pays for one.
     * @property free How many it still wants that nobody else works for.
     */
    data class Bid(val price: Long, val free: Long)

    /**
     * If a hunt takes this drop of its monsters. It leaves all food, as food in the bag that is not of its supplies
     * ends the hunt.
     */
    fun takes(id: Int): Boolean =
        ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id) !in Food.ID_TO_FOOD

    /** What the offers that count for the bot pay for each item, and for how many of it. */
    fun bids(bot: Bot): Map<Int, Bid> {
        val now = System.currentTimeMillis()
        return NativeOutputDemand.exchangeBids(bot).mapValues { (id, bid) ->
            Bid(bid.price.toLong(), (bid.quantity - NativeOutputDemand.deskPromised(bot.world, id, now))
                .coerceAtLeast(0L))
        }
    }

    /**
     * A careful price for a drop that no offer takes: what a shop pays, or High Alchemy for a bot that can cast it, or
     * what an alcher pays it for the piece. Never more than the guide price.
     */
    fun price(bot: Bot, id: Int): Long {
        if (id == COINS) return 1L
        val definition = ItemDefinition.ALL.get(id).orElse(null) ?: return 0L
        if (!definition.isTradeable) return 0L
        val alchemy = if (AlchemyPolicy.canHighAlch(bot)) {
            AlchemyType.HIGH.coinPayout(definition).toLong() - bot.world.economy.peekPrice(Rune.NATURE.id)
        } else AlchemyWorth.alcherPrice(bot, id)?.toLong() ?: 0L
        return minOf(bot.world.economy.peekPrice(id), maxOf(AlchemyWorth.shopPays(bot, id), alchemy))
            .coerceAtLeast(0L)
    }

    /** What one of a drop brings now: the offer for it while one wants more, no more than the guide price. */
    fun unit(bot: Bot, id: Int, bids: Map<Int, Bid>): Long {
        val careful = price(bot, id)
        val bid = bids[id]?.takeIf { it.free > 0L } ?: return careful
        return maxOf(careful, minOf(bid.price, bot.world.economy.peekPrice(id)))
    }

    /** The drops of [units] of an item: what the offers want at their price, and the rest at the careful one. */
    fun drops(bot: Bot, id: Int, units: Double, bids: Map<Int, Bid>): List<Drop> {
        val stackable = id == COINS || ItemDefinition.ALL.get(id).map { it.isStackable }.orElse(false)
        val taken = min(units, (bids[id]?.free ?: 0L).toDouble())
        return listOf(Drop(unit(bot, id, bids), taken, stackable), Drop(price(bot, id), units - taken, stackable))
            .filter { it.units > 0.0 }
    }

    /**
     * The trip of [source] for the bot in [loadout], with the other drops that it can carry and sell.
     *
     * @param wanted What the wanted item brings.
     * @param food How many pieces of food the bot takes along.
     */
    fun trip(bot: Bot, source: EquipmentDropSources.Source, loadout: CombatLoadout, wanted: Long, heal: Int,
             food: Int): Trip? {
        val npcs = ArrayList<Int>()
        val foes = CampChoice.foes(bot, BotGearPurpose.MELEE, loadout, source.zone, source.names) { npc ->
            npcs += npc
            0.0
        }
        val spawns = foes.sumOf { it.spawns }
        if (spawns <= 0) return null
        val bids = bids(bot)
        val others = maxOf(CampChoice.others(bot, source.zone, System.currentTimeMillis()),
            EquipmentDropJobs.hunters(source))
        return trip(foes, source.chance, wanted, heal, others) { kills, eaten ->
            // A drop that the hunt is unlikely to see doesn't pay for it.
            val perKill = HashMap<Int, Double>()
            for ((npc, foe) in npcs.zip(foes)) {
                for ((id, amount) in KillValue.likely(npc, kills)) {
                    perKill.merge(id, amount * foe.spawns / spawns, Double::plus)
                }
            }
            perKill.remove(source.itemId)
            perKill.keys.removeAll { !takes(it) }
            carried(perKill.flatMap { (id, amount) -> drops(bot, id, amount * kills, bids) },
                BAG - min(food, BAG) - OTHER_SLOTS + eaten)
        }
    }
}
