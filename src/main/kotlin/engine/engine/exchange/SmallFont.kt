package engine.exchange

/**
 * The small font of the 377 client, `p11_full`, for text that the server has to break into lines itself, since a widget
 * does not wrap its text.
 *
 * @author cbartram
 */
internal object SmallFont {

    /** How many pixels each character from the space to `~` moves the next one along, as `JagFont` of the client does. */
    private val WIDTHS = intArrayOf(
        3, 3, 5, 9, 7, 11, 7, 4, 3, 3, 7, 7, 4, 5, 3, 4, 7, 4, 7, 6, 5, 6, 7, 5, 7, 7, 3, 4, 6, 6, 6, 6,
        10, 7, 7, 7, 7, 5, 5, 7, 7, 3, 6, 6, 5, 8, 7, 7, 7, 7, 7, 7, 5, 7, 7, 9, 7, 5, 7, 4, 4, 4, 7, 7,
        4, 6, 6, 5, 6, 6, 5, 6, 6, 3, 5, 5, 3, 7, 6, 6, 6, 6, 5, 6, 4, 6, 7, 7, 7, 6, 6, 3, 3, 3, 8
    )

    /** The width of a character that the table does not have. */
    private const val OTHER = 7

    /** Where a word may be broken: before a `(`, after a hyphen, and before the second word of a compound. */
    private val JOINTS = Regex("(?=\\()|(?<=-)|(?=berry|berries|poison|hammer|stone)")

    /** The text that starts a new line in a widget. It is a backslash and an `n`, not a line break. */
    private const val NEW_LINE = "\\n"

    fun width(text: String): Int = text.sumOf { WIDTHS.getOrElse(it - ' ') { OTHER } }

    /**
     * Breaks [text] into lines of at most [width] pixels, at its spaces. A word that is wider is broken at its [JOINTS],
     * and what is still wider is cut. A line that ends within a word gets a hyphen, unless a `(` follows.
     */
    fun wrap(text: String, width: Int): String {
        val lines = ArrayList<String>()
        for (word in text.split(' ')) {
            var space = " "
            for (piece in pieces(word, width)) {
                val joined = lines.lastOrNull()?.let { it + space + piece }
                if (joined != null && width(joined) <= width) lines[lines.lastIndex] = joined
                else {
                    val withinWord = space.isEmpty() && !lines.last().endsWith('-') && !piece.startsWith('(')
                    if (withinWord) lines[lines.lastIndex] += "-"
                    lines += piece
                }
                space = ""
            }
        }
        return lines.joinToString(NEW_LINE)
    }

    /** A word as the parts that may stand in different lines, each of them at most [width] pixels. */
    private fun pieces(word: String, width: Int): List<String> {
        if (width(word) <= width) return listOf(word)
        val pieces = ArrayList<String>()
        for (part in word.split(JOINTS).filter { it.isNotEmpty() }) {
            var rest = part
            while (width(rest) > width) {
                // At least three characters go to the next line.
                var length = rest.length - 3
                while (length > 1 && width(rest.substring(0, length) + "-") > width) length--
                val head = rest.substring(0, length)
                pieces += if (head.endsWith('-')) head else "$head-"
                rest = rest.substring(length)
            }
            pieces += rest
        }
        return pieces
    }
}

/**
 * The widths of the bold font of the client, for a line that has to fit a field.
 *
 * @author cbartram
 */
internal object BoldFont {

    /** The advance of each character from the space to the tilde. */
    private val WIDTHS = intArrayOf(
        4, 4, 7, 14, 9, 12, 12, 4, 5, 5, 10, 8, 4, 8, 4, 7, 9, 7, 9, 8, 8, 8, 9, 7, 9, 9, 4, 5, 7, 9, 7, 9,
        14, 9, 8, 8, 8, 7, 7, 9, 8, 6, 8, 8, 7, 10, 9, 9, 8, 9, 8, 8, 6, 9, 8, 10, 8, 8, 8, 6, 7, 6, 9, 10,
        5, 8, 8, 7, 8, 8, 7, 8, 8, 4, 7, 7, 4, 10, 8, 8, 8, 8, 6, 8, 6, 8, 8, 9, 8, 8, 8, 6, 4, 6, 12
    )

    private const val OTHER = 8

    fun width(text: String): Int = text.sumOf { WIDTHS.getOrElse(it - ' ') { OTHER } }
}
