package engine.coins

import api.predef.*
import api.predef.ext.*
import io.luna.game.model.Position
import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * Fees for a way into a dangerous place. They come out of the inventory first and then out of the bank, so that nobody has
 * to carry them past player killers, and a killer can win them.
 *
 * @author cbartram
 */
object CoinFees {

    private const val COINS = 995

    /**
     * The coins that [plr] carries and has in the bank.
     */
    fun owned(plr: Player): Long =
        plr.inventory.computeAmountForId(COINS).toLong() + plr.bank.computeAmountForId(COINS)

    /**
     * Takes [amount] coins from [plr]. Nothing is taken if the inventory and the bank together lack it.
     */
    fun take(plr: Player, amount: Int): Boolean {
        if (amount <= 0) return true
        if (owned(plr) < amount) return false
        val carried = minOf(plr.inventory.computeAmountForId(COINS), amount)
        if (carried > 0 && !plr.inventory.remove(Item(COINS, carried))) return false
        if (carried < amount && !plr.bank.remove(Item(COINS, amount - carried))) return false
        CoinLedger.live.removed(plr, CoinSource.FEES, amount.toLong())
        return true
    }

    /**
     * Drops a fee of [amount] coins at [position] for [winner], who killed the player that paid it.
     */
    fun drop(winner: Player, position: Position, amount: Int) {
        if (amount <= 0) return
        world.addItem(Item(COINS, amount), position, winner)
        // The fee was counted as removed, and picking it up counts for nothing, so the coins are made again here.
        CoinLedger.live.observed(winner, amount.toLong())
        CoinLedger.live.made(winner, CoinSource.FEES, amount.toLong())
    }
}
