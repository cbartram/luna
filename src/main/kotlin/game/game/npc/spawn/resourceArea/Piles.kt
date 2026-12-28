package game.npc.spawn.resourceArea

import api.predef.*
import api.predef.ext.*
import game.skill.smithing.smithBar.SmithingTable
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * Piles of the Resource Area, who turns what can be got there into banknotes, for [FEE] coins an item.
 *
 * @author cbartram
 */
internal object Piles {

    /**
     * The Old School number of Piles.
     */
    private const val NPC = 13

    const val FEE = 50

    private const val COINS = 995

    val id: Int by lazy { ImportedNpcs.npc(NPC) }

    /**
     * What he takes: the ores, gems, logs and bars of the area, and whatever is smithed from those bars.
     */
    val ITEMS: Set<Int> by lazy {
        setOf(440, 444, 447, 449, 451, 453, // Ores
              1617, 1619, 1621, 1623, // Uncut gems
              1513, 1515, // Magic and yew logs
              2351, 2353, 2357, 2359, 2361, 2363) + // Bars
            SmithingTable.values().flatMap { it.items }.map { it.item.id }
                .filterNot { itemDef(it).name.startsWith("Bronze") }
    }

    fun talk(plr: Player) {
        plr.newDialogue()
            .npc(id, "Hello. I can turn items from around here into",
                 "banknotes, for $FEE coins per item. Just hand me",
                 "the items you'd like me to convert.")
            .open()
    }

    /**
     * Turns as many of [itemId] into notes as [plr] can pay for.
     */
    fun note(plr: Player, itemId: Int) {
        val noted = itemDef(itemId).notedId
        if (itemId !in ITEMS || !noted.isPresent) {
            say(plr, "I can't turn that into banknotes.")
            return
        }
        val amount = minOf(plr.inventory.computeAmountForId(itemId), plr.inventory.computeAmountForId(COINS) / FEE)
        if (amount < 1) {
            say(plr, "That's $FEE coins an item, which you don't have.")
            return
        }
        // The notes may not fit onto a full stack, so this is looked at before anything is taken.
        if (plr.inventory.computeAmountForId(noted.asInt).toLong() + amount > Int.MAX_VALUE) {
            say(plr, "You can't hold that many banknotes.")
            return
        }
        if (plr.inventory.remove(Item(COINS, amount * FEE)) && plr.inventory.remove(Item(itemId, amount))) {
            plr.inventory.add(Item(noted.asInt, amount))
            say(plr, "There you go.")
        }
    }

    private fun say(plr: Player, line: String) {
        plr.newDialogue().npc(id, line).open()
    }
}
