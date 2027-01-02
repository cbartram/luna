package game.content.feroxEnclave

import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * Joins the three pieces of the Voidwaker into the sword, for a fee.
 *
 * @author cbartram
 */
object VoidwakerAssembly {

    const val VOIDWAKER = 8162
    const val HILT = 8164
    const val BLADE = 8166
    const val GEM = 8168

    /**
     * The coins that the work costs.
     */
    const val FEE = 500_000

    private const val COINS = 995

    /**
     * The three pieces of the sword.
     */
    val PIECES = listOf(BLADE, HILT, GEM)

    /**
     * Whether [plr] carries every piece.
     */
    fun hasPieces(plr: Player): Boolean = PIECES.all { plr.inventory.contains(it) }

    /**
     * Whether [plr] carries the fee.
     */
    fun hasFee(plr: Player): Boolean = plr.inventory.computeAmountForId(COINS) >= FEE

    /**
     * Takes the pieces and the fee from [plr] and gives them the sword. Nothing is taken if anything is missing.
     *
     * @return `true` if [plr] got the sword.
     */
    fun assemble(plr: Player): Boolean {
        if (!hasPieces(plr) || !hasFee(plr)) {
            return false
        }
        val inventory = plr.inventory
        PIECES.forEach { inventory.remove(Item(it)) }
        inventory.remove(Item(COINS, FEE))
        inventory.add(Item(VOIDWAKER))
        return true
    }
}
