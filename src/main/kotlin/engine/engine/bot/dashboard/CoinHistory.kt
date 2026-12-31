package engine.bot.dashboard

import engine.coins.CoinFlow
import engine.coins.CoinFlows
import engine.coins.CoinSource
import com.google.common.collect.ImmutableList
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneOffset

/**
 * Keeps what the [engine.coins.CoinLedger] counted, and adds it up by day in UTC.
 *
 * A record with [CoinSample.coins] also says how many coins all bots had at that moment. From one such record to
 * another, that number has changed by what was made minus what was removed, and the rest is unexplained. Thread safe.
 *
 * @param folder The folder of the files, the same as for the other histories of the dashboard.
 * @author cbartram
 */
internal class CoinHistory(folder: Path) {

    private val files = DayFiles(folder, "coins", CoinSample::class.java)

    private val samples = ArrayDeque<CoinSample>()

    /**
     * Reads what earlier runs of the server wrote. Call it once, before anything else.
     */
    @Synchronized
    fun load(now: Instant) {
        samples += files.read(now.toEpochMilli())
    }

    /**
     * Takes in what was counted up to a moment.
     *
     * @param coins How many coins all bots had at that moment, or `null` if nobody has counted them.
     */
    @Synchronized
    fun add(now: Instant, flows: CoinFlows, coins: Long?) {
        if (coins == null && flows.bots.isEmpty() && flows.players.isEmpty()) return
        val time = now.toEpochMilli()
        fun byKey(flows: Map<CoinSource, CoinFlow>) = flows.mapKeys { it.key.key }
        val sample = CoinSample(time, coins, byKey(flows.bots), byKey(flows.players))
        files.add(time, sample)
        samples += sample
        val oldest = DayFiles.dayOf(time).minusDays(DayFiles.KEPT_DAYS)
        while (DayFiles.dayOf(samples.first().time) < oldest) samples.removeFirst()
    }

    /**
     * Every day that is kept, with the newest first.
     */
    @Synchronized
    fun days(): List<CoinDay> {
        val days = ArrayList<CoinDay>()
        // The last count of the coins before the day, and what the bots' records add up to since then.
        var before: Long? = null
        var sinceCount = 0L
        for ((day, records) in samples.groupBy { DayFiles.dayOf(it.time) }) {
            var first = before
            var last: Long? = null
            var checked = 0L
            // What was counted before the day is part of the number that the day starts from.
            var open = 0L
            var carried = sinceCount
            for (record in records) {
                val net = record.bots.orEmpty().values.sumOf { it.made - it.removed }
                if (first != null) open += net
                if (record.coins != null) {
                    if (first == null) {
                        first = record.coins
                    } else {
                        checked += open + carried
                        last = record.coins
                    }
                    open = 0
                    carried = 0
                    before = record.coins
                }
            }
            sinceCount = open + carried
            val change = if (first != null && last != null) last - first else null
            days += CoinDay(day.toString(), day.atStartOfDay(ZoneOffset.UTC).toInstant(),
                total(records.map { it.bots }) { it.made }, total(records.map { it.bots }) { it.removed },
                total(records.map { it.players }) { it.made }, total(records.map { it.players }) { it.removed },
                change?.let { checked }, change, change?.let { it - checked })
        }
        return ImmutableList.copyOf(days.asReversed())
    }

    private fun total(records: List<Map<String, CoinFlow>?>, amountOf: (CoinFlow) -> Long): Map<String, Long> {
        val total = LinkedHashMap<String, Long>()
        for (flows in records) {
            flows?.forEach { (source, flow) ->
                val amount = amountOf(flow)
                if (amount != 0L) total.merge(source, amount, Long::plus)
            }
        }
        return total
    }
}

/**
 * What was counted up to a moment, since the record before it.
 *
 * @property coins How many coins all bots had, if they were counted.
 * @property bots What bots made and removed, by the key of the source.
 * @property players The same of real players.
 * @author cbartram
 */
internal class CoinSample(val time: Long,
                          val coins: Long?,
                          val bots: Map<String, CoinFlow>?,
                          val players: Map<String, CoinFlow>?)

/**
 * The coins of one day in UTC.
 *
 * @property start When the day began.
 * @property made What bots made, by source. Sources without any are left out.
 * @property removed What bots removed.
 * @property playersMade What real players made.
 * @property playersRemoved What real players removed.
 * @property counted What bots made minus what they removed between the counts of their coins that [change] is from.
 * @property change How much the coins of all bots changed between those counts, or `null` if there were not two.
 * @property unexplained The [change] without what was [counted].
 * @author cbartram
 */
data class CoinDay(val day: String,
                   val start: Instant,
                   val made: Map<String, Long>,
                   val removed: Map<String, Long>,
                   val playersMade: Map<String, Long>,
                   val playersRemoved: Map<String, Long>,
                   val counted: Long?,
                   val change: Long?,
                   val unexplained: Long?)
