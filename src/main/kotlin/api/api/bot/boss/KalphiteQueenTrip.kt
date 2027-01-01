package api.bot.boss

import api.bot.action.CombatLoadout
import api.predef.*
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import game.content.warriorsGuild.Defender
import game.npc.spawn.shantayPass.ShantayPass
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot

/**
 * Queen trip requirements. Melee can damage both forms; their icons are defence bonuses.
 * All supplies and gear must already be owned before profit combat can select this destination.
 *
 * @author lare96
 */
internal object KalphiteQueenTrip {
    const val POTION = 2434
    const val ROPE = 954
    val prayerPotions = setOf(2434, 139, 141, 143)
    val supplies = mapOf(POTION to 4, ROPE to 2, ShantayPass.PASS to 1)

    /**
     * The least level in Attack, Strength, Defence and Hitpoints.
     */
    fun combatFloor(group: Boolean): Int = if (group) 80 else 85

    /**
     * The least Prayer level.
     */
    fun prayerFloor(group: Boolean): Int = if (group) 60 else 70

    /**
     * Uses unboosted levels so a temporary potion cannot qualify an underlevelled bot.
     */
    fun levelsReady(bot: Bot, group: Boolean = false): Boolean = bot.combatLevel >= (if (group) 95 else 110) &&
        minOf(bot.attack.staticLevel, bot.strength.staticLevel, bot.defence.staticLevel,
            bot.hitpoints.staticLevel) >= combatFloor(group) && bot.prayer.staticLevel >= prayerFloor(group)

    /**
     * Requires a strong melee weapon and substantial physical armour, independently of combat level. A defender blocks
     * less than a shield but ends the fight sooner, so a bot with one needs less armour.
     */
    fun gearReady(gear: Array<Int?>): Boolean {
        val weapon = gear[Equipment.WEAPON]?.let(::equipDef) ?: return false
        if ((0..2).maxOf { weapon.getBonus(it) } < 60 || weapon.getBonus(10) < 60) return false
        if (gear[Equipment.CHEST] == null || gear[Equipment.LEGS] == null) return false
        val needed = if (gear[Equipment.SHIELD] in Defender.IDS) 150 else 180
        return (5..7).minOf { bonus -> gear.filterNotNull().sumOf { equipDef(it).getBonus(bonus) } } >= needed
    }

    /**
     * Full stock is needed for selection and fresh trips, including ropes even when another player tied them.
     */
    fun ready(bot: Bot, loadout: CombatLoadout, group: Boolean = false): Boolean = levelsReady(bot, group) && gearReady(loadout.gear) &&
        loadout.gear.filterNotNull().all { bot.itemTracker.contains(it) } &&
        supplies.all { (id, amount) -> bot.itemTracker.count(id) >= amount } &&
        BossFood.ownedReady(bot, BossTarget.KALPHITE_QUEEN, group)

    /**
     * Rechecks physical equipment after a pause, degradation or other script changes.
     */
    fun equipped(bot: Bot): Boolean = gearReady(Array(14) { bot.equipment[it]?.id })

    /**
     * Keeps a food reserve for getting out; the last potion dose may be consumed during a kill.
     */
    fun canContinue(bot: Bot, group: Boolean = false): Boolean = levelsReady(bot, group) && equipped(bot) &&
        BossFood.carriedHealing(bot, BossTarget.KALPHITE_QUEEN, group) >
            BossFood.reserveHealing(BossTarget.KALPHITE_QUEEN, group) &&
        (bot.prayer.level > 10 || prayerPotions.any { bot.inventory.contains(it) })
}
