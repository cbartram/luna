package game.combat.npcHooks.vetion

import io.luna.game.model.Position
import io.luna.game.model.area.Area

/**
 * What tells Vet'ion and Calvar'ion apart, who fight alike. Their hitpoints, levels and attack speeds are in the combat
 * definitions of their forms.
 *
 * @property first The NPC of the first form.
 * @property second The NPC of the second, enraged form.
 * @property hounds The NPC of the hounds that the first form calls.
 * @property greaterHounds The NPC of the hounds that the second form calls.
 * @property houndCount How many hounds come at once, each number as likely as the others.
 * @property area The den. Only players in it are hit.
 * @property calm How hard the first form hits.
 * @property enraged How hard the second form hits.
 * @property mostBolts The most bolts of lightning that strike at once.
 * @property enragedTicks The ticks after which the second form turns back into the first one.
 * @author cbartram
 */
class VetionStats(val first: Int,
                  val second: Int,
                  val hounds: Int,
                  val greaterHounds: Int,
                  val houndCount: IntRange,
                  val area: Area,
                  val calm: Hits,
                  val enraged: Hits,
                  val mostBolts: Int = 7,
                  val enragedTicks: Int = 500) {

    /**
     * The highest hits of one form.
     *
     * @property bolt Lightning on the tile of a player.
     * @property edge Lightning on a tile next to the player.
     * @property bash The shield bash.
     */
    class Hits(val bolt: Int, val edge: Int, val bash: Int) {

        /**
         * Returns the highest hit of bolts that strike [tiles] for somebody on the tile [place], or `null` if none reaches it.
         * Bolts that overlap do not add up, and only the strongest counts.
         */
        fun lightning(tiles: List<Position>, place: Position): Int? =
            when (tiles.minOfOrNull { it.computeLongestDistance(place) }) {
                0 -> bolt
                1 -> edge
                else -> null
            }
    }
}
