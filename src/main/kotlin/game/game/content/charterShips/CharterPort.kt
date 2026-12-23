package game.content.charterShips

import game.content.quests.Quest
import game.content.sailing.ShipSearch
import io.luna.game.model.Position

/**
 * The docks that Trader Stan's charter ships call at. A ship sails from each of them to all the others.
 *
 * The ports up to [PRIFDDINAS] are those of Old School RuneScape that the map has. The rest are other docks and shores
 * that a player can walk away from. The crew at every port is in `npc_spawns.jsonc`, within [REACH] of the [dock].
 *
 * @property place The name of the port in the crew's list.
 * @property dock Where passengers go ashore. Bots talk to the crew from here.
 * @property quest The quest that opens the port while quests are gated, or `null` if there is none.
 * @property search What the crew keeps off the ships that leave from here.
 * @author cbartram
 */
enum class CharterPort(val place: String, val dock: Position, val quest: Quest? = null,
                       val search: ShipSearch = ShipSearch.NONE) {
    PORT_SARIM("Port Sarim", Position(3048, 3203)),
    CATHERBY("Catherby", Position(2803, 3421)),
    MUSA_POINT("Musa Point", Position(2951, 3146), search = ShipSearch.RUM),
    BRIMHAVEN("Brimhaven", Position(2772, 3224), search = ShipSearch.RUM),
    PORT_KHAZARD("Port Khazard", Position(2674, 3147)),
    PORT_PHASMATYS("Port Phasmatys", Position(3703, 3497), Quest.PRIEST_IN_PERIL),
    MOS_LE_HARMLESS("Mos Le'Harmless", Position(3676, 2954), Quest.CABIN_FEVER),
    PORT_TYRAS("Port Tyras", Position(2154, 3121), Quest.REGICIDE),
    CORSAIR_COVE("Corsair Cove", Position(2585, 2851)),
    PRIFDDINAS("Prifddinas", Position(2159, 3329), Quest.REGICIDE),
    UNKAH("Ruins of Unkah", Position(3146, 2827)),
    UZER("Uzer Oasis", Position(3506, 3091)),
    AL_KHARID("Al Kharid", Position(3272, 3147)),
    ARDOUGNE("Ardougne", Position(2678, 3275)),
    RELLEKKA("Rellekka", Position(2640, 3692)),
    VOID_KNIGHTS_OUTPOST("Void Knights' Outpost", Position(2659, 2673));

    /**
     * Returns the coins for a trip from here to [port], which grow with the distance. The longest trips cost about 200.
     */
    fun fareTo(port: CharterPort): Int {
        val steps = dock.computeLongestDistance(port.dock) / (TILES_PER_COIN * FARE_STEP)
        return maxOf(LOWEST_FARE, steps * FARE_STEP)
    }

    companion object {

        /**
         * How far from the dock, in tiles, the crew of a port and its passengers may stand.
         */
        const val REACH = 10

        private const val LOWEST_FARE = 30
        private const val FARE_STEP = 5
        private const val TILES_PER_COIN = 8

        /**
         * Returns the port at [position], or `null` if there is none within [REACH].
         */
        fun near(position: Position): CharterPort? = entries.firstOrNull { it.dock.isWithinDistance(position, REACH) }
    }
}
