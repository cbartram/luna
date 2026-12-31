package api.bot.script

import api.bot.action.BotBankSpace
import api.bot.action.trading.BotExchangeMerchant
import api.bot.action.trading.BotItemSpare
import api.predef.itemDef
import io.luna.game.model.def.EquipmentDefinition
import io.luna.game.model.mob.bot.Bot

/**
 * What a bot never alchs, on top of the stock that it works with: the gear it wears or will wear, what an activity
 * needs, its best axe and pickaxe, and the goods it holds to sell as a merchant.
 *
 * @author cbartram
 */
object AlchemyKeep {

    /** Gear that a fight or a place asks for, however little it is worth. */
    private val ACTIVITY_ITEMS = setOf("Anti-dragon shield", "Dragonfire shield", "Mirror shield", "Leaf-bladed spear",
        "Spiny helmet", "Earmuffs", "Face mask", "Nose peg", "Insulated boots", "Slayer gloves", "Rock hammer",
        "Bug lantern", "Witchwood icon", "Dramen staff", "Ghostspeak amulet", "Silverlight")

    /** The copies of each unnoted item that a bot keeps. */
    fun kept(bot: Bot): Map<Int, Int> {
        val kept = HashMap<Int, Int>()
        fun keep(id: Int, copies: Int = 1) {
            kept.merge(id, copies, ::maxOf)
        }
        for ((id, copies) in BotItemSpare.keptGear(bot)) keep(id, copies)
        val owned = (bot.inventory.asSequence() + bot.bank.asSequence() + bot.equipment.asSequence())
            .filterNotNull().map { itemDef(it.id).unnotedId.orElse(it.id) }.toSet()
        for (id in owned) {
            val name = itemDef(id).name
            if (name in ACTIVITY_ITEMS || name.startsWith("Amulet of glory(")) keep(id)
        }
        for (tool in listOf(" pickaxe", " axe")) {
            owned.filter { itemDef(it).name.endsWith(tool) && usable(bot, it) }
                .maxByOrNull { itemDef(it).value }?.let { keep(it) }
        }
        for (holding in BotExchangeMerchant.holdings(bot)) keep(holding.itemId, holding.pieces)
        return kept
    }

    /** The stock that a bot works with and everything that it keeps. */
    fun retained(bot: Bot, stock: Map<Int, Int> = BotBankSpace.retainedStock(bot)): Map<Int, Int> {
        val retained = stock.toMutableMap()
        for ((id, copies) in kept(bot)) retained.merge(id, copies, ::maxOf)
        return retained
    }

    private fun usable(bot: Bot, id: Int): Boolean =
        EquipmentDefinition.ALL.get(id).map { it.meetsAllRequirements(bot) }.orElse(true)
}
