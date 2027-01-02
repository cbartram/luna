package game.npc.spawn.varrock

import api.predef.*
import api.predef.ext.*
import game.skill.crafting.battlestaffCrafting.Battlestaff.Companion.BATTLESTAFF_ITEM
import game.skill.magic.BryophytasStaff
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * Zaff's work on Bryophyta's staff: for a fee he joins a battlestaff with the essence, whatever the Crafting level of
 * the customer.
 *
 * @author cbartram
 */
object ZaffInfusion {

    const val ZAFF = 546

    /**
     * What Zaff asks for one staff.
     */
    const val FEE = 50_000

    private const val COINS = 995

    /**
     * Lets the Zaff with the id [npc] name his price to [plr], or say what is missing.
     */
    fun ask(plr: Player, npc: Int) {
        if (!hasParts(plr)) {
            plr.newDialogue()
                .npc(npc, "Bring me a battlestaff and the essence of", "Bryophyta, and I can join them.")
                .open()
            return
        }
        if (plr.isBot) return pay(plr)
        plr.newDialogue()
            .npc(npc, "I can infuse your battlestaff with that essence.", "It costs ${numF(FEE)} coins.")
            .options("Pay ${numF(FEE)} coins.", { pay(it) },
                     "No, thank you.", { it.overlays.closeWindows() })
            .open()
    }

    /**
     * Takes the fee, the battlestaff and the essence from [plr] and gives them the staff.
     */
    fun pay(plr: Player) {
        plr.overlays.closeWindows()
        if (!hasParts(plr)) return
        val costs = listOf(Item(COINS, FEE), BATTLESTAFF_ITEM, Item(BryophytasStaff.ESSENCE))
        if (!plr.inventory.containsAll(costs)) {
            plr.sendMessage("You need ${numF(FEE)} coins for that.")
            return
        }
        plr.inventory.removeAll(costs)
        plr.inventory.add(Item(BryophytasStaff.EMPTY))
        plr.sendMessage("Zaff infuses your battlestaff with the essence of Bryophyta.")
    }

    /**
     * Whether [plr] carries a battlestaff and the essence.
     */
    fun hasParts(plr: Player): Boolean =
        plr.inventory.contains(BATTLESTAFF_ITEM) && plr.inventory.contains(BryophytasStaff.ESSENCE)
}
