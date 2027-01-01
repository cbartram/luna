package api.killcount

import io.luna.game.model.item.Item
import io.luna.game.model.mob.Player

/**
 * How the players who killed a boss together split its loot. Everybody who did enough rolls the drop table, and gets the
 * part of each amount that their damage was of all damage. Unique drops are the exception: only the top fighter's roll can
 * give one, so that a kill by many is as likely to give one as a kill alone, and [winner] says who gets it.
 *
 * @property players How many players get loot, those with the most damage first.
 * @property least The part of all damage that it takes to get anything. The top fighter always gets loot.
 * @property floor The smallest part of the amounts that somebody gets who did enough.
 * @author cbartram
 */
class LootShare(val players: Int = 10, val least: Double = 0.05, val floor: Double = 0.25) {

    /**
     * What one player gets of a kill.
     *
     * @property damage The damage that the player did.
     * @property part The part of each amount that the player gets, up to 1.
     */
    class Share(val player: Player, val damage: Int, val part: Double) {

        /**
         * The part of [item] that the player gets. What is left of a whole one is a chance, so that a single item is not
         * given to everybody, and all players together get no more than their parts add up to.
         *
         * @param roll A random number from 0 up to 1.
         * @return The items, or `null` if the player gets none.
         */
        fun of(item: Item, roll: Double): Item? {
            val exact = item.amount * part
            val whole = (exact + ROUNDING).toInt()
            val amount = if (roll < exact - whole) whole + 1 else whole
            return if (amount > 0) Item(item.id, amount) else null
        }
    }

    /**
     * Returns the shares of a kill, the largest first. Of two players with the same damage the one who hit first is first.
     *
     * @param damage The damage of everybody who can get loot, in the order of their first hits.
     * @param total The damage of all players, also of those who are gone.
     */
    fun split(damage: Map<Player, Int>, total: Int): List<Share> = damage.entries
        .filter { it.value > 0 }
        .sortedByDescending { it.value }
        .filterIndexed { place, (_, done) -> place == 0 || done >= least * total }
        .take(players)
        .map { (player, done) -> Share(player, done, (done.toDouble() / total).coerceIn(floor, 1.0)) }

    companion object {

        /** Keeps a part that is a whole number from losing one to the rounding of the computer. */
        private const val ROUNDING = 1e-6

        /**
         * Returns who of [shares] gets a unique drop, each as likely as their damage is large.
         *
         * @param roll A random number from 0 up to 1.
         */
        fun winner(shares: List<Share>, roll: Double): Player {
            var left = roll * shares.sumOf { it.damage }
            for (share in shares) {
                left -= share.damage
                if (left < 0) return share.player
            }
            return shares.last().player
        }
    }
}
