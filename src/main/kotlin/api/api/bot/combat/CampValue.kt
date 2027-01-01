package api.bot.combat

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * What an hour of fighting at a place is worth to a fighter: the loot of the kills it gets, less the food it eats,
 * the trips to the place and the risk of dying there. It is plain arithmetic over the numbers it is given, cheap
 * enough to ask for every place when a bot makes a choice.
 *
 * @author cbartram
 */
object CampValue {

    private const val TICKS_AN_HOUR = 6000.0

    /** Ticks to reach the next monster and pick up what the last one left. */
    private const val TICKS_BETWEEN_KILLS = 10.0

    /** A fight may take this share of everything a fighter can eat and take before it risks its life. */
    private const val SAFE_SHARE = 0.25

    /** A monster that heals [amount] each [cooldown] ticks while below half its hitpoints, [times] times at most. */
    data class Healing(val amount: Int, val cooldown: Int, val times: Double)

    /**
     * One kind of monster at a place, as the fighter meets it.
     *
     * @property dealtATick The damage the fighter does to it each tick.
     * @property takenATick The damage it does to the fighter each tick.
     * @property loot What one kill is worth in coins.
     * @property spawns How many of them the place has.
     */
    data class Foe(val hitpoints: Int, val dealtATick: Double, val takenATick: Double, val respawnTicks: Int,
                   val spawns: Int, val loot: Double, val healing: Healing? = null)

    /**
     * @property bites The pieces of food taken on one trip.
     * @property foodHeal What one piece heals.
     * @property foodPrice What one piece costs.
     * @property coinsATick What fighting costs besides food, such as runes.
     */
    data class Supplies(val hitpoints: Int, val bites: Int, val foodHeal: Int, val foodPrice: Long,
                        val coinsATick: Double = 0.0)

    /**
     * @property hitpointsAnHour The hitpoints of the monsters killed in an hour, which is what their Slayer experience
     * comes from.
     */
    data class Worth(val coinsAnHour: Double, val killsAnHour: Double, val deathsAnHour: Double,
                     val hitpointsAnHour: Double = 0.0)

    /**
     * @return The average damage one attack does that hits with [chance] up to [maximumHit] on [hitpoints].
     */
    fun damagePerTick(attackRoll: Double, defenceRoll: Double, maximumHit: Int, speed: Int, hitpoints: Int): Double {
        val chance = if (attackRoll > defenceRoll) 1.0 - (defenceRoll + 2.0) / (2.0 * (attackRoll + 1.0))
            else attackRoll / (2.0 * (defenceRoll + 1.0))
        val most = maximumHit.coerceAtLeast(0).toDouble()
        val left = hitpoints.coerceAtLeast(1).toDouble()
        val hit = if (most <= left) most / 2.0 else (left * (left + 1) / 2.0 + (most - left) * left) / (most + 1.0)
        return chance * hit / speed.coerceAtLeast(1)
    }

    /**
     * @return The roll of an attack or a defence of a [level] with a bonus of [bonus].
     */
    fun roll(level: Int, bonus: Int): Double = (level + 8.0) * (bonus + 64).coerceAtLeast(1)

    /**
     * @return The largest hit of a [strength] level with a bonus of [bonus].
     */
    fun maximumHit(strength: Int, bonus: Int): Int =
        floor(0.5 + (strength + 8.0) * (bonus + 64).coerceAtLeast(1) / 640.0).toInt().coerceAtLeast(1)

    /** Ticks until one monster is dead. */
    internal fun fightTicks(foe: Foe): Double {
        val dealt = foe.dealtATick.coerceAtLeast(1e-3)
        val plain = foe.hitpoints / dealt
        val healing = foe.healing ?: return plain
        val half = foe.hitpoints / 2.0
        val spent = (half + healing.times * healing.amount) / dealt
        val rate = dealt - healing.amount.toDouble() / healing.cooldown
        return half / dealt + if (rate <= 0.0) spent else min(half / rate, spent)
    }

    /**
     * @param foes The kinds of monsters the fighter attacks at the place.
     * @param others How many others fight there already, which share the spawns.
     * @param travelTicks The way to the place, once.
     * @param deathCost What dying there costs in coins.
     */
    fun worth(supplies: Supplies, foes: List<Foe>, others: Int, travelTicks: Int, deathCost: Long): Worth {
        val spawns = foes.sumOf { it.spawns }
        if (spawns <= 0) return Worth(0.0, 0.0, 0.0)
        fun average(value: (Foe) -> Double) = foes.sumOf { value(it) * it.spawns } / spawns
        val ticks = average(::fightTicks)
        val taken = average { it.takenATick * fightTicks(it) }
        val loot = average { it.loot }
        val own = TICKS_AN_HOUR / (ticks + TICKS_BETWEEN_KILLS)
        val grown = foes.sumOf { it.spawns * TICKS_AN_HOUR / (it.respawnTicks + fightTicks(it)) }
        val rate = min(own, grown / (others.coerceAtLeast(0) + 1))
        val heal = supplies.foodHeal.coerceAtLeast(1)
        val supply = supplies.hitpoints + supplies.bites * heal.toDouble()
        val risk = ((taken / supply - SAFE_SHARE) / (1.0 - SAFE_SHARE)).coerceIn(0.0, 1.0)
        // A trip ends when the food is eaten, and after an hour at the latest.
        val kills = min(if (taken > 0.0) supply / taken else rate, rate)
        val whole = if (kills >= 1.0) kills else 0.0
        val hours = max(whole / rate + (2.0 * travelTicks + ticks) / TICKS_AN_HOUR, 1.0 / TICKS_AN_HOUR)
        val eaten = if (whole > 0.0) whole * taken / heal else supplies.bites.toDouble()
        val value = whole * (loot - ticks * supplies.coinsATick) - eaten * supplies.foodPrice - risk * deathCost
        return Worth(value / hours, whole / hours, risk / hours, whole * average { it.hitpoints.toDouble() } / hours)
    }
}
