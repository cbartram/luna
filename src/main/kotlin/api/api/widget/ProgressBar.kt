package api.widget

import io.luna.game.model.mob.Player
import io.luna.net.msg.out.WidgetPositionMessageWriter
import io.luna.util.parser.impl.ImportedWidgets
import java.math.BigInteger

/**
 * The colours of a [ProgressBar]: orange while something is under way, green once it is finished and red once it was
 * aborted. [part] is the end of the name of the box of that colour.
 *
 * @author cbartram
 */
enum class BarColour(val part: String) {
    ORANGE("orange"),
    GREEN("green"),
    RED("red")
}

/**
 * A progress bar that `progress_bar` in `data/tools/interfaces/layout.py` put on a packed screen. It has one box of each
 * colour, which the client remembers where it last was, so every call places all of them.
 *
 * @author cbartram
 */
class ProgressBar(private val boxes: Map<BarColour, Int>, private val width: Int = WIDTH) {

    companion object {

        /**
         * The number of pixels of a full bar, `BAR_WIDTH` of the packer, unless it was packed with another width.
         */
        const val WIDTH = 105
    }

    /**
     * The bar that is called [name] in `imported_widgets.json`, such as `exchange_parts.part`.
     */
    constructor(name: String, width: Int = WIDTH) :
        this(BarColour.entries.associateWith { ImportedWidgets.id("$name.${it.part}") }, width)

    /**
     * Fills [done] of [total] in [colour], so that `show(player, BarColour.GREEN, 40)` is 40% in green. Anything done
     * fills at least a pixel, and nothing done leaves the bar empty.
     */
    fun show(player: Player, colour: BarColour, done: Long, total: Long = 100) {
        require(total > 0) { "total must be above 0, not $total" }
        val pixels = when {
            done <= 0 -> 0
            done >= total -> width
            // The product of the amount and the width may not fit in a long.
            else -> (BigInteger.valueOf(done) * BigInteger.valueOf(width.toLong()) / BigInteger.valueOf(total))
                .toInt().coerceAtLeast(1)
        }
        for ((boxColour, id) in boxes) {
            player.queue(WidgetPositionMessageWriter(id, if (boxColour == colour) pixels else 0, 0))
        }
    }
}
