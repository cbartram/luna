package game.content.fremennikIsles

import api.predef.ext.*
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * What the people of Neitiznot do for a price: Mawnis Burowgar sells his helms and Thakkrad Sigmundson cures yak-hides.
 *
 * TODO Once The Fremennik Isles is added, only players who have finished it get helms.
 *
 * @author cbartram
 */
object FremennikIsles {

    /**
     * The helm of Neitiznot.
     */
    const val HELM = 8004

    /**
     * The coins that one helm costs.
     */
    const val HELM_PRICE = 50_000

    const val YAK_HIDE = 8006
    const val CURED_YAK_HIDE = 8008

    /**
     * The coins that curing one hide costs.
     */
    const val CURING_FEE = 5

    private const val COINS = 995

    /**
     * Sells [plr] as many helms as they ask for, can pay and can carry, up to [amount]. A helm takes a slot of its own, and
     * the coins only free one when all of them are spent.
     *
     * @return How many helms were sold.
     */
    fun sellHelms(plr: Player, amount: Int): Int {
        val coins = plr.inventory.computeAmountForId(COINS)
        if (coins < HELM_PRICE) {
            plr.sendMessage("You need $HELM_PRICE coins to buy a helm.")
            return 0
        }
        val affordable = minOf(amount, coins / HELM_PRICE)
        val free = plr.inventory.computeRemainingSize()
        val freedSlot = if (affordable * HELM_PRICE == coins) 1 else 0
        val sold = if (affordable <= free + freedSlot) affordable else free
        if (sold < 1) {
            plr.sendMessage("You don't have enough room in your pack for a helm.")
            return 0
        }
        if (!plr.inventory.remove(Item(COINS, sold * HELM_PRICE))) return 0
        plr.inventory.add(Item(HELM, sold))
        plr.sendMessage(if (sold == 1) "The burgher hands you his helm." else "The burgher hands you $sold helms.")
        return sold
    }

    /**
     * Cures up to [amount] of the yak-hides that [plr] carries, as far as their coins last.
     *
     * @return How many hides were cured.
     */
    fun cure(plr: Player, amount: Int): Int {
        val hides = plr.inventory.computeAmountForId(YAK_HIDE)
        if (hides == 0) {
            plr.sendMessage("You don't have any yak-hides to cure.")
            return 0
        }
        val cured = minOf(amount, hides, plr.inventory.computeAmountForId(COINS) / CURING_FEE)
        if (cured < 1) {
            plr.sendMessage("You need $CURING_FEE coins for each hide.")
            return 0
        }
        if (!plr.inventory.remove(Item(COINS, cured * CURING_FEE))) return 0
        plr.inventory.remove(Item(YAK_HIDE, cured))
        plr.inventory.add(Item(CURED_YAK_HIDE, cured))
        plr.sendMessage(if (cured == 1) "Thakkrad cures your yak-hide." else "Thakkrad cures $cured yak-hides.")
        return cured
    }
}
