package api.bot.script

import api.bot.action.trading.BotArmourStock
import api.bot.action.trading.BotExchangeBook
import api.bot.action.BotBankSpace
import api.bot.action.trading.BotExchangeMerchant
import api.bot.action.trading.BotItemSpare
import api.predef.SKILL_MINING
import api.predef.SKILL_WOODCUTTING
import api.predef.itemDef
import engine.bot.gear.BotEquipmentPreferences
import engine.bot.gear.BotGearPurpose
import engine.bot.gear.BotGearSelector
import engine.bot.gear.BotItemTracker.Companion.itemOwnershipRevision
import game.skill.mining.Pickaxe
import game.skill.woodcutting.cutTree.Axe
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.item.Equipment
import io.luna.game.model.mob.bot.Bot
import java.util.WeakHashMap

/**
 * What a bot never alchs, on top of the stock that it works with: the gear it wears or will wear, what an activity
 * needs, its best axe and pickaxe, and the goods it holds to sell as a merchant.
 *
 * @author cbartram
 */
object AlchemyKeep {

    /** Gear for this many levels ahead is kept, as [BotItemSpare] does. */
    private const val LEVELS_AHEAD = 5

    /** Gear that a fight or a place asks for, however little it is worth. */
    private val ACTIVITY_ITEMS = setOf("Anti-dragon shield", "Dragonfire shield", "Mirror shield", "Leaf-bladed spear",
        "Spiny helmet", "Earmuffs", "Face mask", "Nose peg", "Insulated boots", "Slayer gloves", "Rock hammer",
        "Bug lantern", "Witchwood icon", "Dramen staff", "Ghostspeak amulet", "Silverlight", "Ring of recoil")

    /** Jewellery with charges that a bot travels with. */
    private val CHARGED_ITEMS = listOf("Amulet of glory(", "Ring of dueling(", "Games necklace(")

    private val styles = listOf(BotGearPurpose.MELEE, BotGearPurpose.RANGED, BotGearPurpose.MAGIC)

    /** How long what a bot keeps is remembered while its items stay the same. */
    private const val REMEMBER_MILLIS = 60_000L

    private class Kept(val revision: Long, val at: Long, val items: Map<Int, Int>)

    private val remembered = WeakHashMap<Bot, Kept>()

    /** The copies of each unnoted item that a bot keeps. Game thread only. */
    fun kept(bot: Bot): Map<Int, Int> {
        val now = System.currentTimeMillis()
        val revision = bot.itemOwnershipRevision
        remembered[bot]?.takeIf { it.revision == revision && now - it.at < REMEMBER_MILLIS }?.let { return it.items }
        return keep(bot).also { remembered[bot] = Kept(revision, now, it) }
    }

    /**
     * If a bot would keep a piece that it does not own yet: what an activity needs, or gear that it can wear soon and
     * that is better than what it keeps for the same slot.
     */
    fun wouldKeep(bot: Bot, id: Int): Boolean {
        if (!BotExchangeBook.open(bot)) return false
        if (needed(id)) return true
        val gear = BotGearSelector.ALL_GEAR_IDS.value[id] ?: return false
        val soon = EquipmentDefinition.ALL.get(id).map { definition ->
            definition.requirements.all { bot.skill(it.id).staticLevel + LEVELS_AHEAD >= it.level }
        }.orElse(false)
        if (!soon) return false
        val kept = kept(bot).keys.mapNotNull { BotGearSelector.ALL_GEAR_IDS.value[it] }.filter { it.index == gear.index }
        return styles.filter { BotEquipmentPreferences.supports(gear, setOf(it)) }.any { style ->
            val score = BotEquipmentPreferences.score(bot, gear, style)
            kept.none {
                BotEquipmentPreferences.supports(it, setOf(style)) &&
                    BotEquipmentPreferences.score(bot, it, style) >= score
            }
        }
    }

    /**
     * The best piece of each slot and style that a bot can wear today. A better one that it can wear in a few levels
     * is kept by [BotItemSpare], and does not replace this one until then.
     */
    private fun wearableNow(bot: Bot, owned: Set<Int>): List<Int> {
        val gear = owned.mapNotNull { BotGearSelector.ALL_GEAR_IDS.value[it] }.filter { piece ->
            EquipmentDefinition.ALL.get(piece.id).map { it.meetsAllRequirements(bot) }.orElse(false)
        }
        return styles.flatMap { style ->
            gear.filter { BotEquipmentPreferences.supports(it, setOf(style)) }.groupBy { it.index }
                .filterKeys { it != Equipment.AMMUNITION }.values.map { pieces ->
                    pieces.maxBy { BotEquipmentPreferences.score(bot, it, style) }.id
                }
        }
    }

    private fun needed(id: Int): Boolean {
        val name = itemDef(id).name
        return name in ACTIVITY_ITEMS || CHARGED_ITEMS.any(name::startsWith)
    }

    private fun keep(bot: Bot): Map<Int, Int> {
        val kept = HashMap<Int, Int>()
        fun keep(id: Int, copies: Int = 1) {
            kept.merge(id, copies, ::maxOf)
        }
        for ((id, copies) in BotItemSpare.keptGear(bot)) keep(id, copies)
        val owned = (bot.inventory.asSequence() + bot.bank.asSequence() + bot.equipment.asSequence())
            .filterNotNull().map { itemDef(it.id).unnotedId.orElse(it.id) }.toSet()
        for (id in owned) if (needed(id)) keep(id)
        for (id in wearableNow(bot, owned)) keep(id)
        // A tool is kept for the level of its work, which is not the level that wielding it asks for.
        val mining = bot.skill(SKILL_MINING).staticLevel
        Pickaxe.entries.filter { it.id in owned && it.level <= mining }.maxByOrNull { it.level }?.let { keep(it.id) }
        val woodcutting = bot.skill(SKILL_WOODCUTTING).staticLevel
        Axe.entries.filter { it.id in owned && it.level <= woodcutting }.maxByOrNull { it.level }?.let { keep(it.id) }
        for (holding in BotExchangeMerchant.holdings(bot)) keep(holding.itemId, holding.pieces)
        return kept
    }

    /** The stock that a bot works with and everything that it keeps. */
    fun retained(bot: Bot, stock: Map<Int, Int> = BotBankSpace.retainedStock(bot)): Map<Int, Int> {
        val retained = stock.toMutableMap()
        if (!BotExchangeBook.open(bot)) return retained
        for ((id, copies) in kept(bot)) retained.merge(id, copies, ::maxOf)
        // The stock of a merchant is for sale and comes on top of what the bot keeps to wear.
        for ((id, pieces) in BotArmourStock.kept(bot)) retained.merge(id, pieces, Int::plus)
        return retained
    }
}
