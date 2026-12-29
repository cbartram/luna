package game.skill.woodcutting.cutTree

/**
 * An enumerated type representing all trees that can be cut down.
 *
 * [respawnTicks] is how long a felled tree takes to grow back, and [despawnTicks] is how many ticks of chopping a
 * standing tree takes before it can fall, or 0 for a tree that falls after one log. Both are Old School's values. See
 * [TreeDepletion] for the timer, and [game.skill.farming.tree.TreeSapling] for the trees of tree patches.
 *
 * @author lare96
 */
enum class Tree(val level: Int,
                val exp: Double,
                val logId: Int,
                val respawnTicks: IntRange,
                val despawnTicks: Int = 0) {
    NORMAL(level = 1,
           exp = 25.0,
           logId = 1511,
           respawnTicks = 60..100),
    ACHEY(level = 1,
          exp = 25.0,
          logId = 2862,
          respawnTicks = 59..98),
    OAK(level = 15,
        exp = 37.5,
        logId = 1521,
        respawnTicks = 14..14,
        despawnTicks = 45),
    WILLOW(level = 30,
           exp = 67.5,
           logId = 1519,
           respawnTicks = 14..14,
           despawnTicks = 50),
    TEAK(level = 35,
         exp = 85.0,
         logId = 6333,
         respawnTicks = 15..15,
         despawnTicks = 50),
    MAPLE(level = 45,
          exp = 100.0,
          logId = 1517,
          respawnTicks = 59..59,
          despawnTicks = 100),
    HOLLOW(level = 45,
           exp = 82.5,
           logId = 3239,
           respawnTicks = 43..43,
           despawnTicks = 60),
    MAHOGANY(level = 50,
             exp = 125.0,
             logId = 6332,
             respawnTicks = 14..14,
             despawnTicks = 100),
    ARCTIC_PINE(level = 54,
                exp = 40.0,
                logId = 8022,
                respawnTicks = 14..14,
                despawnTicks = 140),
    YEW(level = 60,
        exp = 175.0,
        logId = 1515,
        respawnTicks = 99..99,
        despawnTicks = 190),
    MAGIC(level = 75,
          exp = 250.0,
          logId = 1513,
          respawnTicks = 199..199,
          despawnTicks = 390);

    companion object {

        /**
         * Tree item ID -> Tree instance.
         */
        val ALL = values().associateBy { it.logId }
    }
}
