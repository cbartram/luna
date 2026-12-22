package game.npc.spawn.unkah

import game.npc.spawn.shantayPass.ShantayPass
import game.obj.crossings.CrossingRule
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player
import io.luna.util.parser.impl.ImportedNpcs

/**
 * The Shantay guards at the two gates between Unkah and the desert.
 *
 * @author cbartram
 */
object UnkahGuards {

    /**
     * The number of a guard in the cache.
     */
    val ID = ImportedNpcs.npc(10634)

    private const val COINS = 995

    /**
     * Sells [plr] a single pass for the price that Shantay asks, or says what is missing.
     */
    fun sellPass(plr: Player) {
        val pass = Item(ShantayPass.PASS)
        if (plr.inventory.computeAmountForId(COINS) >= CrossingRule.PASS_PRICE && plr.inventory.hasSpaceFor(pass) &&
            plr.inventory.remove(Item(COINS, CrossingRule.PASS_PRICE))) {
            plr.inventory.add(pass)
            plr.sendMessage("You purchase a Shantay Pass.")
        } else {
            plr.sendMessage("You need ${CrossingRule.PASS_PRICE} coins and room in your pack to buy a pass.")
        }
    }
}
