package api.bot.action

import api.predef.*
import io.luna.game.model.mob.bot.brain.BotPkSkill.Kind
import java.util.Locale

/**
 * Counts the fights of bots against players for each combat bracket and each kind of fighter, and writes them to the
 * server's log now and then. The server starts again at zero.
 *
 * @author cbartram
 */
class PkFightStats {

    /**
     * The counts of one kind of fighter in one bracket.
     */
    class Row {
        internal var won = 0
        internal var lost = 0
        internal var left = 0
        internal var specials = 0
        internal var lowSpecials = 0
        internal var combos = 0
        internal var holds = 0
        internal var attacks = 0
        internal var prayed = 0

        override fun toString(): String = String.format(Locale.US,
            "won %d, lost %d, left %d, specials %d (%d at half health or less, %d in combos), holds %d, prayed right %d of %d",
            won, lost, left, specials, lowSpecials, combos, holds, prayed, attacks)
    }

    private val rows = Array(BRACKETS.size) { Array(Kind.entries.size) { Row() } }
    private var changed = false

    /**
     * Returns the counts of [kind] in [bracket].
     */
    fun row(bracket: Int, kind: Kind): Row = rows[bracket][kind.ordinal]

    /**
     * Adds a finished fight of a bot of [level].
     */
    fun add(level: Int, kind: Kind, record: PkFightRecord) {
        val row = row(bracket(level), kind)
        when (record.result()) {
            PkFightRecord.Result.WON -> row.won++
            PkFightRecord.Result.LOST -> row.lost++
            PkFightRecord.Result.LEFT -> row.left++
            PkFightRecord.Result.BROKEN_OFF -> Unit
        }
        row.specials += record.specials
        row.lowSpecials += record.lowSpecials
        row.combos += record.combos
        row.holds += record.holds
        row.attacks += record.attacks
        row.prayed += record.prayed
        changed = true
    }

    /**
     * Writes all counts to the log, unless nothing happened since the last time.
     */
    fun log() {
        if (!changed) return
        changed = false
        for (bracket in BRACKETS.indices) for (kind in Kind.entries) {
            val row = row(bracket, kind)
            if (row.won + row.lost + row.left + row.attacks + row.specials > 0) {
                logger.info("PK fights, level {}, {}: {}", BRACKETS[bracket], kind.name.lowercase(), row)
            }
        }
    }

    companion object {
        private val BRACKETS = listOf("3 to 49", "50 to 69", "70 to 89", "90 and up")

        /**
         * The counts of the running server.
         */
        val live = PkFightStats()

        private fun bracket(level: Int): Int = if (level < 50) 0 else if (level < 70) 1 else if (level < 90) 2 else 3
    }
}
