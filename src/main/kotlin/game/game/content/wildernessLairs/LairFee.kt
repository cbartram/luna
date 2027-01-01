package game.content.wildernessLairs

import api.attr.Attr
import api.attr.getValue
import api.attr.setValue
import api.killcount.CountedBoss
import engine.coins.CoinFees
import io.luna.game.model.mob.Mob
import io.luna.game.model.mob.Player

/**
 * The fee that the lairs of the Wilderness bosses share. Once it is paid, all of them stay open to the player. It is lost
 * to another player who kills the one that paid, between a visit to a lair and the next step out of the Wilderness.
 *
 * Each kill of a boss of these lairs as its top fighter takes [DISCOUNT] coins off the next fee. Paying uses the kills up.
 *
 * @author cbartram
 */
object LairFee {

    /** The fee without a discount. */
    const val FEE = 50_000

    /** What each kill takes off the next fee. */
    const val DISCOUNT = 10_000

    internal var Player.lairFeePaid by Attr.boolean().persist("wilderness_lairs_fee_paid")

    /** What the player paid, which is what a killer gets. */
    internal var Player.lairFeeAmount by Attr.int().persist("wilderness_lairs_fee_amount")

    /** The kills since the last payment. */
    internal var Player.lairFeeKills by Attr.int().persist("wilderness_lairs_fee_kills")

    /** Whether the player was in a lair and has not left the Wilderness since. */
    internal var Player.lairFeeAtStake by Attr.boolean().persist("wilderness_lairs_fee_at_stake")

    /**
     * What [plr] has to pay at the next door, which is nothing for a player who has paid.
     */
    fun due(plr: Player): Int = if (plr.lairFeePaid) 0 else next(plr)

    private fun next(plr: Player): Int = (FEE - DISCOUNT.toLong() * plr.lairFeeKills).coerceIn(0, FEE.toLong()).toInt()

    /**
     * Whether [plr] has paid, or owns what is due.
     */
    fun canPay(plr: Player): Boolean = CoinFees.owned(plr) >= due(plr)

    /**
     * Takes what is due from [plr], and puts the fee at stake for this stay in the Wilderness.
     *
     * @return Whether the way is free now.
     */
    fun pay(plr: Player): Boolean {
        if (!plr.lairFeePaid) {
            val amount = next(plr)
            if (!CoinFees.take(plr, amount)) return false
            plr.lairFeePaid = true
            plr.lairFeeAmount = amount
            plr.lairFeeKills = 0
        }
        plr.lairFeeAtStake = true
        return true
    }

    /**
     * Counts a kill of [boss] for its top fighter [plr], if it lives in a lair that takes the fee.
     */
    fun killed(plr: Player, boss: CountedBoss) {
        if (plr.isEventBot || WildernessLair.entries.none { it.charges && it.boss == boss }) return
        plr.lairFeeKills = minOf(plr.lairFeeKills + 1, FEE / DISCOUNT)
    }

    /**
     * Ends the risk of [plr] to lose the fee.
     */
    fun leftWilderness(plr: Player) {
        if (plr.lairFeeAtStake) plr.lairFeeAtStake = false
    }

    /**
     * Gives the fee of [victim] to [source], if that is another player and the fee is at stake.
     */
    fun died(victim: Player, source: Mob?) {
        if (!victim.lairFeePaid || !victim.lairFeeAtStake || source !is Player || source === victim) return
        val amount = victim.lairFeeAmount
        victim.lairFeePaid = false
        victim.lairFeeAmount = 0
        victim.lairFeeAtStake = false
        CoinFees.drop(source, victim.position, amount)
    }
}
