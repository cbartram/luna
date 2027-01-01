package api.bot.action.trading

import api.bot.action.PvmSpecial
import api.predef.*
import engine.bot.gear.BotEquipmentPreferences
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotGearSelector
import engine.bot.gear.BotItemTracker.Companion.itemTracker
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.def.ItemDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot

/**
 * Tells which gear a bot keeps for itself. What it owns beyond that is spare as far as gear goes. Quest items, tools,
 * untradeable things, stock and what others want are not considered here.
 *
 * @author cbartram
 */
object BotItemSpare {

    /** A piece that the bot can wear this many levels from now is kept. */
    private const val LEVELS_AHEAD = 5

    /** The shards of the odium and the malediction ward, of which three different ones make a ward. */
    private val wardShards = setOf(8147, 8149, 8151, 8153)

    /** Gear that a fight asks for, whatever else is better: dragon fire and Slayer protection. */
    private val protective = setOf(1540, 4156, 4158, 4164, 4166, 4168, 4170, 4551)

    private val styles = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)

    /**
     * Unnoted item id to the copies that the bot keeps as gear. Worn copies count towards it. These are the best piece
     * of each slot and combat style, the best one handed weapon, the best weapon with a special attack, protective gear, ammunition, one of
     * each ward shard and the [BotSavingGoal] piece.
     */
    @JvmStatic
    fun keptGear(bot: Bot): Map<Int, Int> {
        val owned = HashMap<Int, Int>()
        for (entry in bot.itemTracker.entrySet()) owned.merge(unnoted(entry.element), entry.count, Int::plus)
        val gear = owned.keys.mapNotNull { BotGearSelector.ALL_GEAR_IDS.value[it] }.filter { wearableSoon(bot, it.id) }
        val kept = HashMap<Int, Int>()
        for (style in styles) {
            val suited = gear.filter { BotEquipmentPreferences.supports(it, setOf(style)) }
                .map { it to BotEquipmentPreferences.score(bot, it, style) }
            for ((slot, pieces) in suited.groupBy { it.first.index }) {
                if (slot == Equipment.AMMUNITION) continue
                val best = pieces.maxWith(compareBy<Pair<engine.bot.gear.BotGearItem, Int>> { it.second }
                    .thenByDescending { it.first.id })
                kept[best.first.id] = 1
            }
            // A two handed weapon leaves no room for a shield, so the best one handed weapon is kept as well.
            suited.filter { it.first.index == Equipment.WEAPON && !twoHanded(it.first.id) }
                .maxByOrNull { it.second }?.let { kept[it.first.id] = 1 }
            suited.filter { it.first.index == Equipment.WEAPON && PvmSpecial.usable(it.first.id) }
                .maxByOrNull { it.second }?.let { kept[it.first.id] = 1 }
        }
        for (item in gear) {
            if (item.id in protective) kept[item.id] = 1
            // Ammunition and thrown weapons are used up, so all of them are kept.
            if (item.index == Equipment.AMMUNITION || item.index == Equipment.WEAPON && itemDef(item.id).isStackable) {
                kept[item.id] = owned.getValue(item.id)
            }
        }
        for (shard in wardShards) if (shard in owned) kept[shard] = 1
        val worn = HashMap<Int, Int>()
        for (item in bot.equipment) if (item != null) worn.merge(unnoted(item.id), item.amount, Int::plus)
        for ((id, amount) in worn) kept.merge(id, amount, ::maxOf)
        BotSavingGoal.current(bot)?.let { goal -> if (goal.itemId in owned) kept.putIfAbsent(goal.itemId, 1) }
        return kept
    }

    private fun wearableSoon(bot: Bot, id: Int): Boolean =
        EquipmentDefinition.ALL.get(id).map { def ->
            def.requirements.all { bot.skill(it.id).staticLevel + LEVELS_AHEAD >= it.level }
        }.orElse(false)

    private fun twoHanded(id: Int): Boolean = EquipmentDefinition.ALL.get(id).map { it.isTwoHanded }.orElse(false)

    private fun unnoted(id: Int): Int = ItemDefinition.ALL.get(id).map { it.unnotedId.orElse(id) }.orElse(id)
}
