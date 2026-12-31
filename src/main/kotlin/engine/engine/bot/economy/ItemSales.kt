package engine.bot.economy

import engine.bot.dashboard.DayFiles
import engine.bot.dashboard.FillRecord
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/**
 * When each item was last sold on the Grand Exchange. A world begins with the trades that the dashboard keeps on the
 * disk, so that a restart does not make everything look unwanted.
 *
 * @author cbartram
 */
object ItemSales {

    /** How long ago a trade may be that still counts. */
    private val LATELY = Duration.ofDays(3).toMillis()

    private val last = ConcurrentHashMap<Int, Long>()

    /** Takes in a trade of an item. The newest one counts. */
    fun sold(itemId: Int, time: Long) {
        last.merge(itemId, time, ::maxOf)
    }

    /** If somebody has bought the item lately. */
    fun soldLately(itemId: Int, now: Long = System.currentTimeMillis()): Boolean =
        last[itemId]?.let { now - it < LATELY } == true

    /** Reads the kept trades. It reads the disk, so it does not belong on the game thread. */
    fun load(folder: Path = Path.of("data", "dashboard", "history"), now: Long = System.currentTimeMillis()) {
        DayFiles(folder, "exchange-fills", FillRecord::class.java).readEach(now) { sold(it.item, it.time) }
    }

    /** Forgets every trade. */
    internal fun clear() = last.clear()
}
